"""One authorised iPhone, one free team. Apple login is performed separately by the user."""
import os, pathlib, subprocess, re, sys, plistlib
from sideload import cli, trust

def require(v,detail):
    if not v:
        raise SystemExit(detail)

def main():
    trust.configure_system_trust()
    udid = os.environ.get("SSH_ORIGINAL_COMMAND","")
    require(re.fullmatch(r"[0-9a-fA-F]{40}", udid), "Unexpected device ID format")
    paths, settings, store, session = cli._load_session()
    require(not settings.rotate_certificate, "Certificate rotation is not permitted")
    dev = cli.developer_mod.DeveloperServiceClient(session, cli.anisette_mod.AnisetteProvider())
    teams = [t for t in dev.fetch_teams() if t.is_free]
    require(len(teams)==1, "Expected one free Personal Team")
    team=teams[0]
    pathlib.Path("team-selected").touch()
    root=pathlib.Path(__file__).resolve().parent.parent
    src=root/'DawnLab.ipa'
    out=root/'signed-test.ipa'
    args=cli.build_parser().parse_args(["sign",str(src),"--team",team.identifier,"--bundle-id","com.cheeqilu.dawnlab","--output",str(out)])
    result=cli._sign_pipeline(args,udid=udid,device_name="DawnLab test iPhone")
    pathlib.Path("signature-produced").touch()
    require(result.profile.is_free, "Expected a personal development profile")
    verify=root/"check-signed"
    subprocess.run(["ditto","-x","-k",str(out),str(verify)],check=True)
    app=verify/"Payload/DawnLab.app"
    subprocess.run(["codesign","--verify","--strict",str(app)],check=True)
    info=plistlib.loads((app/"Info.plist").read_bytes())
    require(info["CFBundleIdentifier"]==result.resigned_bundle_id,"Unexpected bundle ID")
    p=plistlib.loads(subprocess.check_output(["security","cms","-D","-i",str(app/'embedded.mobileprovision')]))
    require(udid.lower() in [x.lower() for x in p["ProvisionedDevices"]],"Phone not registered")
    require(p["TeamIdentifier"]==[team.identifier],"Wrong team")
    subprocess.run(["codesign","-d","--extract-certificates",str(app)],cwd=verify,check=True)
    require((verify/"codesign0").read_bytes() in p["DeveloperCertificates"],"Wrong certificate")
    out.rename(root/"DawnLab-0.2-device.ipa")
    print("Verified DawnLab 0.2 for this iPhone.")
if __name__=="__main__":
    main()
