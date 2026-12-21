"""Offline rehearsal: no Apple session, real devices, or distributable files."""
from test_cli import home, fake_sign_stack, FakeDeveloperService, FakeKeychainStore, make_profile
from sideload import cli, errors
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.serialization import pkcs12
from dataclasses import replace
from datetime import datetime, timezone, timedelta
from pathlib import Path
from types import SimpleNamespace
import os, subprocess, pytest

device = "a" * 40
app_id = "com.cheeqilu.dawnlab"
# Capture real modules before pytest installs the upstream test doubles.
real = [(m, n, getattr(m,n)) for m, names in [
    (cli.csr_mod, ["generate_private_key","create_csr"]),
    (cli.ipa_mod, ["extract_ipa","repack_ipa"]),
    (cli.signer_mod, ["KeychainSigner"]),
    (cli.profile_mod, ["assert_profile_usable"]),
    (cli.entitlements_mod, ["read_entitlements","build_entitlements"])
] for n in names]

@pytest.mark.parametrize("matches", [True, False])
def test_cloud_device_without_usb(fake_sign_stack, tmp_path, monkeypatch, matches):
    for mod, name, value in real:
        monkeypatch.setattr(mod, name, value)
    issued = []
    def issue(self, csr_pem, machine_name, team, machine_id):
        csr = x509.load_pem_x509_csr(csr_pem.encode())
        assert csr.is_signature_valid
        issuer = ec.generate_private_key(ec.SECP256R1())
        now = datetime.now(timezone.utc)
        name = x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME,"DawnLab offline fixture")])
        cert = (x509.CertificateBuilder().subject_name(csr.subject).issuer_name(name)
                .serial_number(x509.random_serial_number()).public_key(csr.public_key())
                .not_valid_before(now-timedelta(minutes=1)).not_valid_after(now+timedelta(hours=1))
                .sign(issuer,hashes.SHA256()))
        issued.append(cert.public_bytes(serialization.Encoding.DER))
        return SimpleNamespace(certificate_pem=cert.public_bytes(serialization.Encoding.PEM))
    def profile(self, app, team):
        assert [d.identifier for d in self.registered] == [device]
        assert app.bundle_identifier == app_id
        return replace(make_profile("TEST-PROFILE",app_id,7),
              developer_certificates=tuple(issued),device_ids=(device if matches else "b"*40,))
    def check_temp_p12(self,path,password,note):
        key,cert,_=pkcs12.load_key_and_certificates(Path(path).read_bytes(),password.encode())
        assert cert.public_bytes(serialization.Encoding.DER) == issued[0]
        assert key.public_key() == cert.public_key()
        return "-"   # Test only: the macOS ad-hoc identity cannot install this IPA.
    monkeypatch.setattr(FakeDeveloperService,"create_development_certificate",issue)
    monkeypatch.setattr(FakeDeveloperService,"fetch_provisioning_profile",profile)
    monkeypatch.setattr(FakeKeychainStore,"find_identity",lambda self, team:None)
    monkeypatch.setattr(FakeKeychainStore,"import_identity",check_temp_p12)
    out=tmp_path/"test-only.ipa"
    ipa=Path(os.environ["RUNNER_TEMP"])/"DawnLab.ipa"
    args=cli.build_parser().parse_args(["sign",str(ipa),"--bundle-id",app_id,"--output",str(out)])
    if not matches:
        with pytest.raises(errors.DeviceNotProvisionedError):
            cli._sign_pipeline(args,udid=device,device_name="Offline fixture")
        assert not out.exists()
        return
    result=cli._sign_pipeline(args,udid=device,device_name="Offline fixture")
    assert result.resigned_bundle_id == app_id and len(issued)==1
    subprocess.run(["ditto","-x","-k",str(out),str(tmp_path/"verify")],check=True)
    app=tmp_path/"verify/Payload/DawnLab.app"
    subprocess.run(["codesign","--verify","--strict",str(app)],check=True)
    assert (app/"embedded.mobileprovision").read_bytes()==result.profile.data
