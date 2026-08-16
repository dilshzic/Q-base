package com.algorithmx.q_base.feature.content_import.presentation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.algorithmx.q_base.core.designsystem.components.reusable.UnifiedTopAppBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportWizardScreen(
    viewModel: ImportViewModel,
    source: String? = null,
    targetId: String? = null,
    onBack: () -> Unit,
    onProfileClick: () -> Unit,
    onNavigateToCollection: (collectionId: String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val collections by viewModel.collections.collectAsStateWithLifecycle()
    val extractedText by viewModel.extractedText.collectAsStateWithLifecycle()
    val selectedCategoryId by viewModel.selectedCategoryId.collectAsStateWithLifecycle()
    val collectionName by viewModel.newCollectionName.collectAsStateWithLifecycle()
    val collectionDesc by viewModel.newCollectionDescription.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val isAddingDoc by viewModel.isAddingDoc.collectAsStateWithLifecycle()
    
    LaunchedEffect(Unit) {
        viewModel.setInitialSource(source, targetId)
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.reset()
        }
    }

    // BackHandler for wizard step navigation
    val isNotAtStart = uiState !is ImportStep.ChooseMethod
    androidx.activity.compose.BackHandler(enabled = isNotAtStart) {
        when (uiState) {
            is ImportStep.NameAndDestination, is ImportStep.MediaInput -> viewModel.navigateTo(ImportStep.ChooseMethod)
            is ImportStep.ExtractionIngest -> viewModel.navigateTo(ImportStep.ChooseMethod)
            is ImportStep.Configure -> viewModel.navigateTo(ImportStep.NameAndDestination)
            is ImportStep.Review -> viewModel.navigateTo(ImportStep.NameAndDestination)
            is ImportStep.ExtractionOverview -> viewModel.navigateTo(ImportStep.ExtractionIngest)
            is ImportStep.Error -> viewModel.reset()
            else -> onBack()
        }
    }

    val stepProgress by animateFloatAsState(
        targetValue = viewModel.currentStepNumber().toFloat() / viewModel.totalSteps(),
        animationSpec = tween(400), label = "progress"
    )

    Scaffold(
        topBar = {
            UnifiedTopAppBar(
                title = "Create Collection",
                currentUser = currentUser,
                onProfileClick = onProfileClick,
                isLarge = false,
                titleCentered = true,
                navigationIcon = {
                    IconButton(onClick = {
                        if (isNotAtStart) {
                            when (uiState) {
                                is ImportStep.NameAndDestination -> viewModel.navigateTo(ImportStep.ChooseMethod)
                                is ImportStep.Configure -> viewModel.navigateTo(ImportStep.NameAndDestination)
                                is ImportStep.Review -> viewModel.navigateTo(ImportStep.NameAndDestination)
                                is ImportStep.ExtractionOverview -> viewModel.navigateTo(ImportStep.ExtractionIngest)
                                is ImportStep.ExtractionIngest -> viewModel.navigateTo(ImportStep.ChooseMethod)
                                is ImportStep.Error -> viewModel.reset()
                                else -> onBack()
                            }
                        } else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            // Premium Progress indicator
            LinearProgressIndicator(
                progress = { stepProgress },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )

            AnimatedContent(
                targetState = uiState,
                transitionSpec = {
                    (fadeIn(tween(350, 90)) + slideInHorizontally { it / 2 })
                        .togetherWith(fadeOut(tween(250)) + slideOutHorizontally { -it / 2 })
                },
                label = "WizardStep",
                modifier = Modifier.weight(1f)
            ) { step ->
                when (step) {
                    is ImportStep.ChooseMethod -> ChooseMethodScreen(
                        onGenerateClick = { viewModel.navigateTo(ImportStep.NameAndDestination) },
                        onExtractClick = { viewModel.navigateTo(ImportStep.ExtractionIngest) },
                        onManualClick = { onNavigateToCollection("new") } // Navigates to collection view
                    )
                    // Map both states to the same CommonWizardFirstScreen so importing references does not proceed
                    is ImportStep.NameAndDestination, is ImportStep.MediaInput -> CommonWizardFirstScreen(
                        description = collectionDesc,
                        extractedText = extractedText,
                        collections = collections,
                        selectedCategoryId = selectedCategoryId,
                        onDescriptionChanged = { viewModel.updateNewCollectionDescription(it) },
                        onCategorySelected = { viewModel.selectCategory(it) },
                        onRawTextUpdated = { viewModel.onRawTextUpdated(it) },
                        onImagePicked = { viewModel.onImagePicked(it) },
                        onPdfPicked = { viewModel.onPdfPicked(it) },
                        onNext = {
                            viewModel.selectMethod("GENERATE")
                            viewModel.navigateTo(ImportStep.Configure("GENERATE"))
                        }
                    )
                    is ImportStep.Configure -> {
                        if (step.mode == "IMPORT") {
                            ImportConfigView(onProceed = { types, instructions ->
                                viewModel.startDirectImport(types, instructions)
                            })
                        } else {
                            GenerateConfigView(onProceed = { config ->
                                viewModel.startAiGeneration(config)
                            })
                        }
                    }
                    is ImportStep.Processing -> {
                        if (step.message.contains("extracting", ignoreCase = true) || 
                            step.message.contains("Analyzing", ignoreCase = true) || 
                            step.message.contains("Extracting", ignoreCase = true)) {
                            ExtractionWizardSecondScreen(statusMessage = step.message)
                        } else {
                            WaitingView(step.message)
                        }
                    }
                    is ImportStep.Review -> ReviewView(
                        count = step.questionCount,
                        collectionName = collectionName,
                        collections = collections,
                        selectedCategoryId = selectedCategoryId,
                        onNameChanged = { viewModel.updateNewCollectionName(it) },
                        onCategorySelected = { viewModel.selectCategory(it) },
                        onFinished = {
                            viewModel.promoteResponse(step.responseId, collectionName) { collectionId ->
                                viewModel.reset()
                                onNavigateToCollection(collectionId)
                            }
                        }
                    )
                    is ImportStep.ExtractionIngest -> {
                        val docs by viewModel.extractedDocs.collectAsStateWithLifecycle()
                        val selectedPaperTypes by viewModel.selectedPaperTypes.collectAsStateWithLifecycle()
                        ExtractionWizardFirstScreen(
                            extractedDocs = docs,
                            selectedPaperTypes = selectedPaperTypes,
                            isAddingDoc = isAddingDoc,
                            onTogglePaperType = { viewModel.togglePaperType(it) },
                            onAddPdf = { viewModel.addPdf(it) },
                            onAddOcr = { viewModel.addOcr(it) },
                            onAddClipboard = { viewModel.addClipboard(it) },
                            onRemoveDoc = { viewModel.removeDoc(it) },
                            onProceed = { viewModel.startPaperExtraction() }
                        )
                    }
                    is ImportStep.ExtractionOverview -> {
                        ExtractionWizardFourthScreen(
                            response = step.response,
                            collectionName = collectionName,
                            onNameChanged = { viewModel.updateNewCollectionName(it) },
                            onManualEditClick = {
                                viewModel.promoteResponse(step.responseId, collectionName) { collectionId ->
                                    onNavigateToCollection(collectionId)
                                }
                            },
                            onFinished = {
                                viewModel.promoteResponse(step.responseId, collectionName) { collectionId ->
                                    onBack()
                                }
                            }
                        )
                    }
                    is ImportStep.Error -> ErrorView(
                        message = step.message,
                        onRetry = { viewModel.handleRetry() }
                    )
                    is ImportStep.Extracting -> WaitingView("Extracting text from ${step.source}...")
                    else -> Box(Modifier.fillMaxSize())
                }
            }
        }
    }
}