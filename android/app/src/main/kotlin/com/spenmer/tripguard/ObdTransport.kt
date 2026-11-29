package com.spenmer.tripguard

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import com.spenmer.tripguard.domain.ElmReadReply
import com.spenmer.tripguard.domain.DiagnosticSnapshotPolicy
import com.spenmer.tripguard.domain.DtcReadResult
import com.spenmer.tripguard.domain.ReadMetric
import com.spenmer.tripguard.domain.ReadOnlyObd
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class ObdReading(val metric:ReadMetric,val value:Double,val recordedAt:Long)
internal data class ObdSnapshot(val readings:List<ObdReading>,val dtc:DtcReadResult,val dtcAt:Long)

/** User-selected bonded classic SPP device, finite stationary snapshot; never sends ECU write commands. */
@SuppressLint("MissingPermission")
internal suspend fun readObdSnapshot(device:BluetoothDevice):ObdSnapshot = suspendCancellableCoroutine { continuation ->
    val socket=try { device.createRfcommSocketToServiceRecord(UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")) }
        catch(e:Exception){continuation.resumeWithException(e);return@suspendCancellableCoroutine}
    val worker=Executors.newSingleThreadExecutor()
    val timer=Executors.newSingleThreadScheduledExecutor()
    fun close(){runCatching{socket.close()}}
    continuation.invokeOnCancellation{close();worker.shutdownNow();timer.shutdownNow()}
    val timeout=timer.schedule({close()},30,TimeUnit.SECONDS)
    worker.execute {
        try {
            socket.connect()
            val input=socket.inputStream
            val output=socket.outputStream
            fun exchange(command:String):String {
                output.write((command+"\r").toByteArray(Charsets.US_ASCII));output.flush()
                val result=StringBuilder()
                while(result.length<4096){
                    val b=input.read()
                    check(b>=0){"Adapter disconnected"}
                    if(b==62)return result.toString()
                    result.append(b.toChar())
                }
                error("Adapter reply exceeds limit")
            }
            // Adapter formatting/protocol selection only; no vehicle configuration or code clearing.
            for(command in listOf("ATE0","ATL0","ATS0","ATH0","ATSP0")){
                val reply=exchange(command)
                check(reply.lineSequence().any{it.trim().equals("OK",true)}){"Adapter setup not accepted"}
            }
            val readings=ReadMetric.entries.mapNotNull{metric->
                val reply=exchange(ReadOnlyObd.request(metric))
                ElmReadReply.measurement(metric,reply)?.let{ObdReading(metric,it,System.currentTimeMillis())}
            }
            val dtc=DiagnosticSnapshotPolicy.storedCodes(exchange("03"))
            if(continuation.isActive)continuation.resume(ObdSnapshot(readings,dtc,System.currentTimeMillis()))
        }catch(e:Exception){if(continuation.isActive)continuation.resumeWithException(e)}
        finally{timeout.cancel(false);close();timer.shutdownNow();worker.shutdown()}
    }
}
