package com.danilkinkin.buckwheat.wallet

import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.errorForReport
import com.danilkinkin.buckwheat.util.generateExpensesPdf
import com.danilkinkin.buckwheat.util.toLocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun rememberExportPDF(
    appViewModel: AppViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    activityResultRegistryOwner: ActivityResultRegistryOwner? = null,
): () -> Unit {
    if (activityResultRegistryOwner === null) return {}

    var createPdfFileLauncher: ManagedActivityResultLauncher<String, Uri?>? = null

    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    val startPeriodDate by remember {
        mutableStateOf(spendsViewModel.startPeriodDate.value?.toLocalDate())
    }
    val finishPeriodDate by remember {
        mutableStateOf(spendsViewModel.finishPeriodDate.value?.let {
            LocalDate.now().coerceAtMost(it.toLocalDate())
        })
    }

    val snackbarSuccess = stringResource(R.string.export_to_pdf_success)
    val snackbarFailed  = stringResource(R.string.export_to_pdf_failed)

    val yearFmt = DateTimeFormatter.ofPattern("yyyy")
    val from = if (yearFmt.format(startPeriodDate) == yearFmt.format(finishPeriodDate)) {
        DateTimeFormatter.ofPattern("dd-MM").format(startPeriodDate)
    } else {
        DateTimeFormatter.ofPattern("dd-MM-yyyy").format(startPeriodDate)
    }
    val to       = DateTimeFormatter.ofPattern("dd-MM-yyyy").format(finishPeriodDate)
    val fileName = stringResource(R.string.export_to_pdf_file_name, from, to)

    CompositionLocalProvider(LocalActivityResultRegistryOwner provides activityResultRegistryOwner) {
        createPdfFileLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/pdf")
        ) { uri ->
            if (uri == null) {
                appViewModel.showSnackbar(snackbarFailed)
                return@rememberLauncherForActivityResult
            }
            coroutineScope.launch {
                try {
                    val spends     = spendsViewModel.spends.value ?: emptyList()
                    val budget     = spendsViewModel.budget.value ?: BigDecimal.ZERO
                    val currency   = spendsViewModel.currency.value!!
                    val startDate  = spendsViewModel.startPeriodDate.value!!
                    val finishDate = spendsViewModel.finishPeriodDate.value!!

                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            generateExpensesPdf(
                                outputStream = out,
                                spends       = spends,
                                budget       = budget,
                                currency     = currency,
                                startDate    = startDate,
                                finishDate   = finishDate,
                            )
                        }
                    }
                    appViewModel.showSnackbar(snackbarSuccess)
                } catch (e: Exception) {
                    context.errorForReport = e.stackTraceToString()
                    appViewModel.showSnackbar(snackbarFailed)
                }
            }
        }
    }

    return {
        try {
            createPdfFileLauncher?.launch("$fileName.pdf")
        } catch (e: Exception) {
            context.errorForReport = e.stackTraceToString()
            appViewModel.showSnackbar(snackbarFailed)
        }
    }
}
