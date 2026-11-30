package com.example.ui.navigation

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.data.SchoolRepository
import com.example.data.UserRole
import com.example.data.attemptAutoSignIn
import com.example.data.authStateFlow
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.login.LoginScreen
import com.example.ui.parent.ParentDashboardScreen
import com.example.ui.student.StudentDashboardScreen
import com.example.ui.teacher.TeacherDashboardScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

sealed class Screen(val route: String) {
    object Login : Screen("login")
    object AdminDashboard : Screen("admin_dashboard")
    object TeacherDashboard : Screen("teacher_dashboard")
    object StudentDashboard : Screen("student_dashboard")
    object ParentDashboard : Screen("parent_dashboard")
}

@Composable
fun AppNavigation() {
    val context = LocalContext.current
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val scope = rememberCoroutineScope()

    val firebaseUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    // Silently connect Firebase backend session when an authorized Google account is available
    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    // Attach Firestore backend listeners only when Firebase Auth is active; detach cleanly on dispose
    DisposableEffect(firebaseUser?.uid) {
        val u = firebaseUser
        if (u != null) {
            SchoolRepository.attachFirestoreSession(
                uid = u.uid,
                email = u.email,
                displayName = u.displayName
            )
        }
        onDispose {
            if (u != null) {
                SchoolRepository.detachFirestoreSession(clearSchoolUser = false)
            }
        }
    }

    val navController = rememberNavController()
    val currentUser by SchoolRepository.currentUser.collectAsStateWithLifecycle()
    val startDestination = remember {
        when (SchoolRepository.currentUser.value?.role) {
            UserRole.SUPER_ADMIN -> Screen.AdminDashboard.route
            UserRole.TEACHER -> Screen.TeacherDashboard.route
            UserRole.STUDENT -> Screen.StudentDashboard.route
            UserRole.PARENT -> Screen.ParentDashboard.route
            null -> Screen.Login.route
        }
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable(Screen.Login.route) {
            LoginScreen(
                onLoginSuccess = { role ->
                    when (role) {
                        UserRole.SUPER_ADMIN -> navController.navigate(Screen.AdminDashboard.route) {
                            popUpTo(Screen.Login.route) { inclusive = true }
                        }
                        UserRole.TEACHER -> navController.navigate(Screen.TeacherDashboard.route) {
                            popUpTo(Screen.Login.route) { inclusive = true }
                        }
                        UserRole.STUDENT -> navController.navigate(Screen.StudentDashboard.route) {
                            popUpTo(Screen.Login.route) { inclusive = true }
                        }
                        UserRole.PARENT -> navController.navigate(Screen.ParentDashboard.route) {
                            popUpTo(Screen.Login.route) { inclusive = true }
                        }
                    }
                }
            )
        }
        composable(Screen.AdminDashboard.route) {
            key(currentUser?.loginId ?: "none") {
                AdminDashboardScreen(
                    onLogout = {
                        navController.navigate(Screen.Login.route) {
                            popUpTo(Screen.AdminDashboard.route) { inclusive = true }
                        }
                    }
                )
            }
        }
        composable(Screen.TeacherDashboard.route) {
            key(currentUser?.loginId ?: "none") {
                TeacherDashboardScreen(
                    onLogout = {
                        navController.navigate(Screen.Login.route) {
                            popUpTo(Screen.TeacherDashboard.route) { inclusive = true }
                        }
                    }
                )
            }
        }
        composable(Screen.StudentDashboard.route) {
            key(currentUser?.loginId ?: "none") {
                StudentDashboardScreen(
                    onLogout = {
                        navController.navigate(Screen.Login.route) {
                            popUpTo(Screen.StudentDashboard.route) { inclusive = true }
                        }
                    }
                )
            }
        }
        composable(Screen.ParentDashboard.route) {
            key(currentUser?.loginId ?: "none") {
                ParentDashboardScreen(
                    onLogout = {
                        navController.navigate(Screen.Login.route) {
                            popUpTo(Screen.ParentDashboard.route) { inclusive = true }
                        }
                    }
                )
            }
        }
    }
}
