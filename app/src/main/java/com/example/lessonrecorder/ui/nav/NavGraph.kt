package com.example.lessonrecorder.ui.nav

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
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

/**
 * Назад: не выталкиваем стартовый экран (пустой NavHost выглядел как «зависание») и игнорируем
 * повторное нажатие, пока идёт анимация перехода.
 */
private fun NavController.back() {
    if (previousBackStackEntry != null && currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) popBackStack()
}

/** Вперёд: двойное нажатие не открывает один и тот же экран дважды. */
private fun NavController.go(route: String) = navigate(route) { launchSingleTop = true }

@Composable
fun NavGraph() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                onRecord = { nav.go("record") },
                onOpen = { nav.go("detail/${Uri.encode(it)}") },     // id содержит '/'
                onSettings = { nav.go("settings") },
                onProcessing = { nav.go("processing") },
                onAbout = { nav.go("about") })
        }
        composable("record") { RecordScreen(onBack = { nav.back() }) }
        composable("processing") { ProcessingScreen(onBack = { nav.back() }) }
        composable("detail/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) {
            LessonDetailScreen(onBack = { nav.back() })
        }
        composable("settings") { SettingsScreen(onBack = { nav.back() }, onAbout = { nav.go("about") }) }
        composable("about") { AboutScreen(onBack = { nav.back() }) }
    }
}
