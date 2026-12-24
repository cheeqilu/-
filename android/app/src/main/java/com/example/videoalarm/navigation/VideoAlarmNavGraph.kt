package com.example.videoalarm.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.example.videoalarm.PermissionComposable
import com.example.videoalarm.PermissionDestination
import com.example.videoalarm.ui.alarm.AlarmEntryDestination
import com.example.videoalarm.ui.alarm.AlarmEntryScreen

import com.example.videoalarm.ui.home.HomeDestination
import com.example.videoalarm.ui.home.HomeScreen

@Composable
fun VideoAlarmNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier
) {
    NavHost(navController = navController, startDestination = HomeDestination.route, modifier = modifier) {
        composable(PermissionDestination.route) {
            PermissionComposable(onPermissionsGranted = { navController.popBackStack() })
        }
        composable(HomeDestination.route) {
            HomeScreen(
                navigateToAlarmEntry = { navController.navigate(AlarmEntryDestination.route) },
                navigateToPermissions = { navController.navigate(PermissionDestination.route) }
            )
        }
        composable(AlarmEntryDestination.route) {
            AlarmEntryScreen(
                navigateBack = { navController.popBackStack() },
                navigateUp = { navController.navigateUp() },
                navigateToPermissions = { navController.navigate(PermissionDestination.route) }
            )
        }
    }
}
