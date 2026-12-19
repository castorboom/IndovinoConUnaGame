package it.indovinoconuna.app.party.join

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailabilityLight
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.common.MlKit
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

internal sealed interface ScanResult {
    data class Read(val content: String) : ScanResult
    data object Cancelled : ScanResult

    /** Lo scanner si sta ancora scaricando. */
    data object Preparing : ScanResult
    data object Failed : ScanResult
}

internal interface QrScanner {
    /** false dove non si può scansionare. Prepara anche ciò che serve alla prima scansione. Non fallisce mai. */
    suspend fun available(): Boolean

    /** Apre la fotocamera e aspetta un QR. Non fallisce mai. */
    suspend fun scan(): ScanResult
}

/** Lo scanner di Google Play Services: la fotocamera la usa lui, all'app non serve alcun permesso. */
internal class GmsQrScanner(context: Context) : QrScanner {
    private val context = context.applicationContext

    private val scanner by lazy {
        mlKit(this.context)
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
        GmsBarcodeScanning.getClient(this.context, options)
    }

    override suspend fun available(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val found = GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
            // Il modulo si scarica una volta sola per tutto il dispositivo: se c'è già non succede nulla.
            if (found) ModuleInstall.getClient(context).installModules(ModuleInstallRequest.newBuilder().addApi(scanner).build())
            found
        }.getOrDefault(false)
    }

    override suspend fun scan(): ScanResult = suspendCancellableCoroutine { waiting ->
        fun done(result: ScanResult) {
            if (waiting.isActive) waiting.resume(result)
        }
        try {
            scanner.startScan()
                .addOnSuccessListener { code -> done(code.rawValue?.let(ScanResult::Read) ?: ScanResult.Failed) }
                .addOnCanceledListener { done(ScanResult.Cancelled) }
                .addOnFailureListener { done(scanFailure((it as? MlKitException)?.errorCode)) }
        } catch (_: Exception) {
            done(ScanResult.Failed)
        }
    }

    private companion object {
        private var ready = false

        /** Lo avvierebbe MlKitInitProvider a ogni apertura dell'app, TV compresa: il manifest lo toglie. */
        @Synchronized
        fun mlKit(context: Context) {
            if (!ready) MlKit.initialize(context)
            ready = true
        }
    }
}

internal fun scanFailure(code: Int?): ScanResult = when (code) {
    MlKitException.CODE_SCANNER_CANCELLED, MlKitException.CODE_SCANNER_TASK_IN_PROGRESS -> ScanResult.Cancelled
    MlKitException.CODE_SCANNER_UNAVAILABLE -> ScanResult.Preparing
    else -> ScanResult.Failed
}
