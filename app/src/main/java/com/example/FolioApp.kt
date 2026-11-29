package com.example

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.model.DocumentFormat
import com.example.data.repository.FolioRepository
import com.example.ui.editor.DocumentEditorScreen
import com.example.ui.library.LibraryShellScreen
import com.example.ui.onboarding.OnboardingScreen
import com.example.ui.theme.FolioTheme
import com.example.viewmodel.DocumentEditorViewModel
import com.example.viewmodel.LibraryViewModel

private const val ROUTE_LIBRARY = "library"
private const val ROUTE_EDITOR_PATTERN = "editor/{docId}?edit={edit}&pos={pos}"

private fun editorRoute(docId: Long, startInEditMode: Boolean, initialPos: Int?): String {
    val posArg = initialPos ?: -1
    return "editor/$docId?edit=$startInEditMode&pos=$posArg"
}

@Composable
fun FolioApp(
    repository: FolioRepository,
    incomingUri: Uri?,
    onIncomingUriConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val libraryViewModel: LibraryViewModel = viewModel(
        factory = LibraryViewModel.Factory(repository)
    )
    val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            libraryViewModel.importUri(uri)
        }
    }

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            libraryViewModel.completeOnboarding()
            libraryViewModel.importUri(incomingUri)
            onIncomingUriConsumed()
        }
    }

    FolioTheme(themeMode = libraryState.preferences.themeMode) {
        val prefsLoaded = libraryState.preferences.isLoaded
        val showOnboarding = prefsLoaded && !libraryState.preferences.onboardingCompleted

        if (!prefsLoaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            )
        } else {
            AnimatedContent(
                targetState = showOnboarding,
                transitionSpec = {
                    (fadeIn(tween(340)) + scaleIn(initialScale = 0.97f, animationSpec = tween(340)))
                        .togetherWith(fadeOut(tween(240)))
                },
                label = "onboarding_to_app"
            ) { onboardingActive ->
                if (onboardingActive) {
                    OnboardingScreen(
                        onFinished = { libraryViewModel.completeOnboarding() },
                        onOpenFileImmediately = {
                            libraryViewModel.completeOnboarding()
                            openDocumentLauncher.launch(DocumentFormat.allSupportedMimeTypes)
                        }
                    )
                } else {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_LIBRARY
                    ) {
                        composable(ROUTE_LIBRARY) {
                            LibraryShellScreen(
                                viewModel = libraryViewModel,
                                onOpenDevicePicker = {
                                    openDocumentLauncher.launch(DocumentFormat.allSupportedMimeTypes)
                                },
                                onOpenDocument = { docId, startInEdit, initialPos ->
                                    navController.navigate(editorRoute(docId, startInEdit, initialPos))
                                }
                            )
                        }

                        composable(
                            route = ROUTE_EDITOR_PATTERN,
                            arguments = listOf(
                                navArgument("docId") { type = NavType.LongType },
                                navArgument("edit") { type = NavType.BoolType; defaultValue = false },
                                navArgument("pos") { type = NavType.IntType; defaultValue = -1 }
                            )
                        ) { backStackEntry ->
                            val docId = backStackEntry.arguments?.getLong("docId") ?: -1L
                            val startEdit = backStackEntry.arguments?.getBoolean("edit") ?: false
                            val posRaw = backStackEntry.arguments?.getInt("pos") ?: -1
                            val posOverride = if (posRaw >= 0) posRaw else null

                            val editorViewModel: DocumentEditorViewModel = viewModel(
                                key = "editor_${docId}_${posRaw}",
                                factory = DocumentEditorViewModel.Factory(
                                    documentId = docId,
                                    initialEditMode = startEdit,
                                    initialUnitOverride = posOverride,
                                    repository = repository
                                )
                            )

                            DocumentEditorScreen(
                                viewModel = editorViewModel,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}
