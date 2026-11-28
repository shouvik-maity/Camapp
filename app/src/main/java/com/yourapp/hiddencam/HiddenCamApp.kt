package com.yourapp.hiddencam

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yourapp.hiddencam.fusion.DefaultRiskScorer
import com.yourapp.hiddencam.fusion.ReportData
import com.yourapp.hiddencam.fusion.ScanSession
import com.yourapp.hiddencam.fusion.BaselineFilter
import com.yourapp.hiddencam.data.SELECTED_BASELINE_ID
import com.yourapp.hiddencam.data.ScanDatabase
import com.yourapp.hiddencam.data.ScanPersistence
import com.yourapp.hiddencam.scan.AndroidCameraSweepScanner
import com.yourapp.hiddencam.scan.AndroidWifiScanner
import com.yourapp.hiddencam.ui.camera.CameraSweepScreen
import com.yourapp.hiddencam.ui.home.HomeScreen
import com.yourapp.hiddencam.ui.permissions.PermissionsScreen
import com.yourapp.hiddencam.ui.report.ReportScreen
import com.yourapp.hiddencam.ui.report.ReportPdfExporter
import com.yourapp.hiddencam.ui.checklist.ChecklistScreen
import com.yourapp.hiddencam.ui.wifi.WifiScanScreen
import com.yourapp.hiddencam.viewmodel.CameraSweepViewModel
import com.yourapp.hiddencam.viewmodel.WifiScanViewModel
import com.yourapp.hiddencam.viewmodel.LanScanViewModel
import com.yourapp.hiddencam.viewmodel.BleHuntViewModel
import com.yourapp.hiddencam.viewmodel.viewModelFactory
import com.yourapp.hiddencam.scan.AndroidBleScanner
import com.yourapp.hiddencam.scan.AndroidLanScanner
import com.yourapp.hiddencam.scan.scanSettings
import com.yourapp.hiddencam.ui.history.HistoryScreen
import com.yourapp.hiddencam.ui.settings.SettingsScreen
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.map

@Composable
fun HiddenCamApp() {
    val navController = rememberNavController()
    val context = LocalContext.current
    val database = remember(context) { ScanDatabase.get(context) }

    NavHost(navController = navController, startDestination = "permissions") {
        composable("permissions") {
            PermissionsScreen(onContinue = { navController.navigate("home") })
        }
        composable("home") {
            HomeScreen(navController)
        }
        composable("history") { HistoryScreen(database) }
        composable("settings") { SettingsScreen(database) }
        composable("wifi") {
            val context = LocalContext.current
            val viewModel: WifiScanViewModel = viewModel(
                factory = viewModelFactory { WifiScanViewModel(AndroidWifiScanner(context)) },
            )
            WifiScanScreen(viewModel)
        }
        composable("bluetooth") {
            val viewModel: BleHuntViewModel = viewModel(factory = viewModelFactory { BleHuntViewModel(context) })
            com.yourapp.hiddencam.ui.bluetooth.HuntScreen(viewModel)
        }
        composable("network") {
            val context = LocalContext.current
            val viewModel: LanScanViewModel = viewModel(
                factory = viewModelFactory { LanScanViewModel(AndroidLanScanner(context)) },
            )
            com.yourapp.hiddencam.ui.network.NetworkScanScreen(viewModel)
        }
        composable("camera") {
            val context = LocalContext.current
            val viewModel: CameraSweepViewModel = viewModel(
                factory = viewModelFactory { CameraSweepViewModel(AndroidCameraSweepScanner(context)) },
            )
            CameraSweepScreen(viewModel)
        }
        composable("checklist") { ChecklistScreen() }
        composable("report") {
            val session by ScanSession.state.collectAsState()
            val selectedBaselineId by context.scanSettings.data
                .map { it[SELECTED_BASELINE_ID] }
                .collectAsState(initial = null)
            var baselineKeys by remember { mutableStateOf(emptySet<String>()) }
            LaunchedEffect(selectedBaselineId) {
                baselineKeys = selectedBaselineId
                    ?.let { database.scanDao().baseline(it) }
                    ?.let(ScanPersistence::baselineKeys)
                    .orEmpty()
            }
            val findings = BaselineFilter.apply(
                session.findings.values.flatten().distinctBy { it.id },
                baselineKeys,
            )
            val scorer = DefaultRiskScorer()
            val (score, level) = scorer.score(findings)
            val report = ReportData(
                score = score,
                level = level,
                findings = findings,
                coverage = session.coverage,
                timestamp = System.currentTimeMillis(),
                notes = session.notes,
                startedAt = session.startedAt,
            )
            ReportScreen(
                report = report,
                onSaveReport = {
                    database.scanDao().insertReport(ScanPersistence.report(report))
                },
                onSaveBaseline = { placeName ->
                    val baseline = ScanPersistence.baseline(placeName, report)
                    database.scanDao().insertBaseline(baseline)
                    context.scanSettings.edit { it[SELECTED_BASELINE_ID] = baseline.id }
                },
                onSharePdf = { ReportPdfExporter.share(context, report) },
            )
        }
    }
}
