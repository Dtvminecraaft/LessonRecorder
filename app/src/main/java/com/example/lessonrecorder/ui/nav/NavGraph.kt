package com.example.lessonrecorder.ui.nav

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.lessonrecorder.ui.about.AboutScreen
import com.example.lessonrecorder.ui.detail.LessonDetailScreen
import com.example.lessonrecorder.ui.home.HomeScreen
import com.example.lessonrecorder.ui.processing.ProcessingScreen
import com.example.lessonrecorder.ui.record.RecordScreen
import com.example.lessonrecorder.ui.settings.SettingsScreen

@Composable
fun NavGraph() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                onRecord = { nav.navigate("record") },
                onOpen = { nav.navigate("detail/${Uri.encode(it)}") },     // id содержит '/'
                onSettings = { nav.navigate("settings") },
                onProcessing = { nav.navigate("processing") },
                onAbout = { nav.navigate("about") })
        }
        composable("record") { RecordScreen(onBack = { nav.popBackStack() }) }
        composable("processing") { ProcessingScreen(onBack = { nav.popBackStack() }) }
        composable("detail/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) {
            LessonDetailScreen(onBack = { nav.popBackStack() })
        }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }, onAbout = { nav.navigate("about") }) }
        composable("about") { AboutScreen(onBack = { nav.popBackStack() }) }
    }
}
