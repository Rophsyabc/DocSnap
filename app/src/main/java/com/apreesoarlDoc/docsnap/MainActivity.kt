package com.apreesoarlDoc.docsnap

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.apreesoarlDoc.docsnap.monetization.QuotaState
import com.apreesoarlDoc.docsnap.ui.home.HomeScreen
import com.apreesoarlDoc.docsnap.ui.paywall.ProPaywallSheet
import com.apreesoarlDoc.docsnap.ui.paywall.QuotaGateDialog
import com.apreesoarlDoc.docsnap.ui.scanner.IdCardScanScreen
import com.apreesoarlDoc.docsnap.ui.theme.DocSnapTheme
import com.apreesoarlDoc.docsnap.ui.tools.CompressScreen
import com.apreesoarlDoc.docsnap.ui.tools.MergeScreen
import com.apreesoarlDoc.docsnap.ui.tools.OcrTextScreen
import com.apreesoarlDoc.docsnap.ui.tools.PageOrganizerScreen
import com.apreesoarlDoc.docsnap.ui.tools.ProtectPdfScreen
import com.apreesoarlDoc.docsnap.ui.tools.SignatureScreen
import com.apreesoarlDoc.docsnap.ui.viewer.PdfViewerScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as DocSnapApp).container

        setContent {
            DocSnapTheme {
                val navController = rememberNavController()
                val scope = rememberCoroutineScope()

                val isPro by container.billingManager.isPro.collectAsState()
                val plans by container.billingManager.plans.collectAsState()
                val isAdReady by container.adManager.isRewardedAdReady.collectAsState()
                val scannerState by container.scannerPrewarmer.state.collectAsState()
                val quotaState by container.quotaManager.quotaState.collectAsState(
                    initial = QuotaState(
                        dailyFreeRemaining = 3,
                        rewardedBonusRemaining = 0,
                        successfulExportsTotal = 0
                    )
                )

                var gateReason by remember { mutableStateOf<String?>(null) }
                var showPaywall by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    container.documentRepository.loadDocuments()
                }

                val checkCanExport: suspend () -> Boolean = {
                    container.quotaManager.canPerformAction(isPro)
                }
                val consumeExportCredit: suspend () -> Unit = {
                    container.quotaManager.consumeSuccessCredit(isPro)
                }

                NavHost(
                    navController = navController,
                    startDestination = "home"
                ) {
                    composable("home") {
                        HomeScreen(
                            documentRepository = container.documentRepository,
                            quotaState = quotaState,
                            isPro = isPro,
                            scannerModuleState = scannerState,
                            checkCanExport = checkCanExport,
                            consumeExportCredit = consumeExportCredit,
                            onRequestUnlockGate = { reason -> gateReason = reason },
                            onOpenProPaywall = { showPaywall = true },
                            onOpenDocument = { id -> navController.navigate("viewer/$id") },
                            onOpenIdCardMode = { navController.navigate("idcard") },
                            onOpenMergeMode = { navController.navigate("merge") },
                            onOpenCompressMode = { id ->
                                navController.navigate(if (id != null) "compress?docId=$id" else "compress")
                            },
                            onOpenSignMode = { id ->
                                navController.navigate(if (id != null) "sign?docId=$id" else "sign")
                            },
                            onOpenOrganizeMode = { id ->
                                navController.navigate(if (id != null) "organize?docId=$id" else "organize")
                            },
                            onOpenOcrMode = { id ->
                                navController.navigate(if (id != null) "ocr?docId=$id" else "ocr")
                            },
                            onOpenProtectMode = { id ->
                                navController.navigate(if (id != null) "protect?docId=$id" else "protect")
                            }
                        )
                    }

                    composable("idcard") {
                        IdCardScanScreen(
                            idCardEngine = container.idCardLayoutEngine,
                            documentRepository = container.documentRepository,
                            checkCanExport = checkCanExport,
                            consumeExportCredit = consumeExportCredit,
                            onRequestUnlockGate = { reason -> gateReason = reason },
                            onPdfCreated = { id ->
                                navController.navigate("viewer/$id") {
                                    popUpTo("home")
                                }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable("merge") {
                        MergeScreen(
                            documentRepository = container.documentRepository,
                            mergeEngine = container.mergeEngine,
                            checkCanExport = checkCanExport,
                            consumeExportCredit = consumeExportCredit,
                            onRequestUnlockGate = { reason -> gateReason = reason },
                            onMerged = { id ->
                                navController.navigate("viewer/$id") {
                                    popUpTo("home")
                                }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = "compress?docId={docId}",
                        arguments = listOf(
                            navArgument("docId") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }
                        )
                    ) { backStackEntry ->
                        CompressScreen(
                            initialDocId = backStackEntry.arguments?.getString("docId"),
                            documentRepository = container.documentRepository,
                            compressEngine = container.compressEngine,
                            isPro = isPro,
                            hasBonusCredits = quotaState.rewardedBonusRemaining > 0,
                            checkCanExport = checkCanExport,
                            consumeExportCredit = consumeExportCredit,
                            onRequestUnlockGate = { reason -> gateReason = reason },
                            onCompressed = { id ->
                                navController.navigate("viewer/$id") {
                                    popUpTo("home")
                                }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = "sign?docId={docId}",
                        arguments = listOf(
                            navArgument("docId") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }
                        )
                    ) { backStackEntry ->
                        SignatureScreen(
                            initialDocId = backStackEntry.arguments?.getString("docId"),
                            documentRepository = container.documentRepository,
                            signatureRepository = container.signatureRepository,
                            signatureEngine = container.signatureEngine,
                            checkCanExport = checkCanExport,
                            consumeExportCredit = consumeExportCredit,
                            onRequestUnlockGate = { reason -> gateReason = reason },
                            onSigned = { id ->
                                navController.navigate("viewer/$id") {
                                    popUpTo("home")
                                }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = "organize?docId={docId}",
                        arguments = listOf(
                            navArgument("docId") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }
                        )
                    ) { backStackEntry ->
                        PageOrganizerScreen(
                            initialDocId = backStackEntry.arguments?.getString("docId"),
                            documentRepository = container.documentRepository,
                            organizerEngine = container.pageOrganizerEngine,
                            checkCanExport = checkCanExport,
                            consumeExportCredit = consumeExportCredit,
                            onRequestUnlockGate = { reason -> gateReason = reason },
                            onOrganized = { id ->
                                navController.navigate("viewer/$id") {
                                    popUpTo("home")
                                }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = "protect?docId={docId}",
                        arguments = listOf(
                            navArgument("docId") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }
                        )
                    ) { backStackEntry ->
                        ProtectPdfScreen(
                            initialDocId = backStackEntry.arguments?.getString("docId"),
                            documentRepository = container.documentRepository,
                            protectEngine = container.protectEngine,
                            isPro = isPro,
                            hasBonusCredits = quotaState.rewardedBonusRemaining > 0,
                            checkCanExport = checkCanExport,
                            consumeExportCredit = consumeExportCredit,
                            onRequestUnlockGate = { reason -> gateReason = reason },
                            onProtected = { id ->
                                navController.navigate("viewer/$id") {
                                    popUpTo("home")
                                }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = "ocr?docId={docId}",
                        arguments = listOf(
                            navArgument("docId") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }
                        )
                    ) { backStackEntry ->
                        OcrTextScreen(
                            initialDocId = backStackEntry.arguments?.getString("docId"),
                            documentRepository = container.documentRepository,
                            ocrEngine = container.ocrEngine,
                            isPro = isPro,
                            hasBonusCredits = quotaState.rewardedBonusRemaining > 0,
                            onRequestUnlockGate = { reason -> gateReason = reason },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = "viewer/{docId}",
                        arguments = listOf(navArgument("docId") { type = NavType.StringType })
                    ) { backStackEntry ->
                        val docId = backStackEntry.arguments?.getString("docId").orEmpty()
                        PdfViewerScreen(
                            docId = docId,
                            documentRepository = container.documentRepository,
                            onSignClick = { id -> navController.navigate("sign?docId=$id") },
                            onOrganizeClick = { id -> navController.navigate("organize?docId=$id") },
                            onCompressClick = { id -> navController.navigate("compress?docId=$id") },
                            onOcrClick = { id -> navController.navigate("ocr?docId=$id") },
                            onProtectClick = { id -> navController.navigate("protect?docId=$id") },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }

                gateReason?.let { reason ->
                    QuotaGateDialog(
                        reason = reason,
                        isRewardedAdReady = isAdReady,
                        onWatchAd = {
                            gateReason = null
                            container.adManager.showRewardedAd(
                                activity = this@MainActivity,
                                onRewardEarned = {
                                    scope.launch {
                                        container.quotaManager.grantRewardedBonus()
                                        Toast.makeText(
                                            this@MainActivity,
                                            "+5 PDF exports unlocked!",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                onAdUnavailable = { msg ->
                                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                                }
                            )
                        },
                        onOpenProPaywall = {
                            gateReason = null
                            showPaywall = true
                        },
                        onDismiss = { gateReason = null }
                    )
                }

                if (showPaywall) {
                    ProPaywallSheet(
                        plans = plans,
                        onSelectPlan = { plan ->
                            container.billingManager.purchase(
                                activity = this@MainActivity,
                                plan = plan,
                                onSuccess = {
                                    showPaywall = false
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Welcome to DocSnap Pro!",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onError = { err ->
                                    Toast.makeText(this@MainActivity, err, Toast.LENGTH_LONG).show()
                                }
                            )
                        },
                        onRestorePurchases = {
                            container.billingManager.restorePurchases { restored, msg ->
                                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                                if (restored) showPaywall = false
                            }
                        },
                        onDismiss = { showPaywall = false }
                    )
                }
            }
        }
    }
}
