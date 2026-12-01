package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ai.GeminiTutorRepository
import com.example.auth.AuthScreen
import com.example.data.TuitionRepository
import com.example.firebase.configureAppCheck
import com.example.model.StudentProfile
import com.example.model.UiState
import com.example.ui.screens.BookScannerScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.LearningScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ProfileSetupScreen
import com.example.ui.screens.ProgressScreen
import com.example.ui.screens.RevisionScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.TeacherScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.theme.LavenderPrimary
import com.example.ui.theme.VidyaTutorTheme
import com.example.viewmodel.ClassroomViewModel
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.ScannerViewModel
import com.example.voice.TeacherVoiceManager
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

object AppRoutes {
    const val SPLASH = "splash"
    const val WELCOME = "welcome"
    const val PROFILE_SETUP = "profile_setup"
    const val DASHBOARD = "dashboard"
    const val SCANNER = "scanner"
    const val LIBRARY = "library"
    const val LEARNING = "learning/{bookId}"
    const val TEACHER = "teacher/{bookId}"
    const val REVISION = "revision/{bookId}"
    const val PROGRESS = "progress"
    const val SETTINGS = "settings"

    fun learning(bookId: String) = "learning/$bookId"
    fun teacher(bookId: String) = "teacher/$bookId"
    fun revision(bookId: String) = "revision/$bookId"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mandatory Step 1: Configure App Check with launch intent before any UI or Firebase ops
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            VidyaTutorTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppContent()
                }
            }
        }
    }
}

@Composable
fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedTuitionApp(
                currentUserId = user.uid,
                onSignedOut = { currentUser = null }
            )
        }
    }
}

@Composable
fun AuthenticatedTuitionApp(
    currentUserId: String,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()

    val activityStoreOwner = checkNotNull(
        androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current
    )

    val mainViewModel: MainViewModel = viewModel(
        viewModelStoreOwner = activityStoreOwner,
        key = "main_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                MainViewModel(TuitionRepository(db), currentUserId)
            }
        }
    )

    val scannerViewModel: ScannerViewModel = viewModel(
        viewModelStoreOwner = activityStoreOwner,
        key = "scanner_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                ScannerViewModel(TuitionRepository(db), GeminiTutorRepository(app.applicationContext), currentUserId)
            }
        }
    )

    val voiceManager = remember(currentUserId) { TeacherVoiceManager(context.applicationContext) }
    DisposableEffect(voiceManager) {
        onDispose { voiceManager.release() }
    }

    val profileState by mainViewModel.profileState.collectAsStateWithLifecycle()
    val booksState by mainViewModel.booksState.collectAsStateWithLifecycle()
    val qaHistoryState by mainViewModel.qaHistoryState.collectAsStateWithLifecycle()
    val isSaving by mainViewModel.isSaving.collectAsStateWithLifecycle()
    val actionMessage by mainViewModel.actionMessage.collectAsStateWithLifecycle()
    val greetingStatus by mainViewModel.greetingStatus.collectAsStateWithLifecycle()

    val loadedProfile = (profileState as? UiState.Success)?.data
    val books = (booksState as? UiState.Success)?.data.orEmpty()
    val qaHistory = (qaHistoryState as? UiState.Success)?.data.orEmpty()

    NavHost(
        navController = navController,
        startDestination = AppRoutes.SPLASH
    ) {
        composable(AppRoutes.SPLASH) {
            SplashScreen(
                isProfileReady = profileState !is UiState.Loading,
                hasProfile = loadedProfile != null,
                onNavigateNext = { hasProfile ->
                    val dest = if (hasProfile) AppRoutes.DASHBOARD else AppRoutes.WELCOME
                    navController.navigate(dest) {
                        popUpTo(AppRoutes.SPLASH) { inclusive = true }
                    }
                }
            )
        }

        composable(AppRoutes.WELCOME) {
            WelcomeScreen(
                onContinueToProfile = {
                    navController.navigate(AppRoutes.PROFILE_SETUP)
                }
            )
        }

        composable(AppRoutes.PROFILE_SETUP) {
            ProfileSetupScreen(
                existingProfile = loadedProfile,
                isSaving = isSaving,
                statusMessage = actionMessage,
                onSaveProfile = { name, cls, board, lang, voice, rate ->
                    mainViewModel.saveStudentProfile(
                        studentName = name,
                        studentClass = cls,
                        board = board,
                        language = lang,
                        voicePreset = voice,
                        speechRate = rate,
                        isNewProfile = loadedProfile == null,
                        onSaved = {
                            navController.navigate(AppRoutes.DASHBOARD) {
                                popUpTo(AppRoutes.WELCOME) { inclusive = true }
                            }
                        }
                    )
                }
            )
        }

        composable(AppRoutes.DASHBOARD) {
            val activeProfile = loadedProfile ?: StudentProfile(userId = currentUserId, studentName = "Student")
            androidx.compose.runtime.LaunchedEffect(profileState) {
                if (profileState is UiState.Success) {
                    mainViewModel.triggerLoginGreetingIfNeeded(loadedProfile, voiceManager)
                }
            }
            if (profileState is UiState.Error) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = (profileState as UiState.Error).message,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            } else {
                HomeDashboardScreen(
                    profile = activeProfile,
                    books = books,
                    greetingStatus = greetingStatus,
                    onScanBook = { navController.navigate(AppRoutes.SCANNER) },
                    onOpenLibrary = { navController.navigate(AppRoutes.LIBRARY) },
                    onContinueBook = { bookId -> navController.navigate(AppRoutes.learning(bookId)) },
                    onOpenRevision = { bookId -> navController.navigate(AppRoutes.revision(bookId)) },
                    onOpenProgress = { navController.navigate(AppRoutes.PROGRESS) },
                    onOpenSettings = { navController.navigate(AppRoutes.SETTINGS) }
                )
            }
        }

        composable(AppRoutes.SCANNER) {
            val activeProfile = loadedProfile ?: StudentProfile(userId = currentUserId, studentName = "Student")
            BookScannerScreen(
                viewModel = scannerViewModel,
                profile = activeProfile,
                onBack = { navController.popBackStack() },
                onBookSaved = { bookId ->
                    navController.navigate(AppRoutes.learning(bookId)) {
                        popUpTo(AppRoutes.SCANNER) { inclusive = true }
                    }
                }
            )
        }

        composable(AppRoutes.LIBRARY) {
            LibraryScreen(
                books = books,
                onBack = { navController.popBackStack() },
                onScanNewBook = { navController.navigate(AppRoutes.SCANNER) },
                onOpenBookLearn = { bookId -> navController.navigate(AppRoutes.learning(bookId)) },
                onOpenBookRevision = { bookId -> navController.navigate(AppRoutes.revision(bookId)) },
                onDeleteBook = { bookId -> mainViewModel.deleteBook(bookId, context) }
            )
        }

        composable(
            route = AppRoutes.LEARNING,
            arguments = listOf(navArgument("bookId") { type = NavType.StringType })
        ) { backStackEntry ->
            val bookId = backStackEntry.arguments?.getString("bookId").orEmpty()
            val classroomVm: ClassroomViewModel = viewModel(
                viewModelStoreOwner = activityStoreOwner,
                key = "class_${currentUserId}_$bookId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        ClassroomViewModel(
                            repository = TuitionRepository(db),
                            geminiTutor = GeminiTutorRepository(app.applicationContext),
                            voiceManager = voiceManager,
                            currentUserId = currentUserId,
                            bookId = bookId
                        )
                    }
                }
            )
            LearningScreen(
                viewModel = classroomVm,
                onBack = {
                    voiceManager.stopSpeaking()
                    voiceManager.stopListening()
                    navController.popBackStack()
                },
                onOpenTeacherScreen = { navController.navigate(AppRoutes.teacher(bookId)) },
                onOpenRevisionScreen = { navController.navigate(AppRoutes.revision(bookId)) }
            )
        }

        composable(
            route = AppRoutes.TEACHER,
            arguments = listOf(navArgument("bookId") { type = NavType.StringType })
        ) { backStackEntry ->
            val bookId = backStackEntry.arguments?.getString("bookId").orEmpty()
            val classroomVm: ClassroomViewModel = viewModel(
                viewModelStoreOwner = activityStoreOwner,
                key = "class_${currentUserId}_$bookId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        ClassroomViewModel(
                            repository = TuitionRepository(db),
                            geminiTutor = GeminiTutorRepository(app.applicationContext),
                            voiceManager = voiceManager,
                            currentUserId = currentUserId,
                            bookId = bookId
                        )
                    }
                }
            )
            TeacherScreen(
                viewModel = classroomVm,
                onBackToBookPage = { navController.popBackStack() }
            )
        }

        composable(
            route = AppRoutes.REVISION,
            arguments = listOf(navArgument("bookId") { type = NavType.StringType })
        ) { backStackEntry ->
            val bookId = backStackEntry.arguments?.getString("bookId").orEmpty()
            val classroomVm: ClassroomViewModel = viewModel(
                viewModelStoreOwner = activityStoreOwner,
                key = "class_${currentUserId}_$bookId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        ClassroomViewModel(
                            repository = TuitionRepository(db),
                            geminiTutor = GeminiTutorRepository(app.applicationContext),
                            voiceManager = voiceManager,
                            currentUserId = currentUserId,
                            bookId = bookId
                        )
                    }
                }
            )
            RevisionScreen(
                viewModel = classroomVm,
                onBack = { navController.popBackStack() }
            )
        }

        composable(AppRoutes.PROGRESS) {
            val activeProfile = loadedProfile ?: StudentProfile(userId = currentUserId, studentName = "Student")
            ProgressScreen(
                profile = activeProfile,
                books = books,
                qaHistory = qaHistory,
                onBack = { navController.popBackStack() }
            )
        }

        composable(AppRoutes.SETTINGS) {
            val activeProfile = loadedProfile ?: StudentProfile(userId = currentUserId, studentName = "Student")
            SettingsScreen(
                profile = activeProfile,
                isSaving = isSaving,
                statusMessage = actionMessage,
                onSave = { name, cls, board, lang, voice, rate ->
                    mainViewModel.saveStudentProfile(name, cls, board, lang, voice, rate)
                },
                onBack = { navController.popBackStack() },
                onSignedOut = onSignedOut
            )
        }
    }
}
