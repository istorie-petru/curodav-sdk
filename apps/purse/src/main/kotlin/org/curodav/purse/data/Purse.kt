/** The one place the app's money lives on the phone: the kept copy, the waiting changes, and sending them. */
package org.curodav.purse.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.curodav.purse.refreshWidgets
import org.curodav.sdk.ApiException
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.Money
import org.curodav.sdk.ScheduledMoney
import org.curodav.sdk.addMoney
import org.curodav.sdk.changeMoney
import org.curodav.sdk.deleteMoney
import org.curodav.sdk.money
import org.curodav.sdk.moneyOverview
import org.curodav.sdk.postScheduled

data class PurseState(val kept: Kept = Kept(), val ops: List<Op> = emptyList(), val syncing: Boolean = false, val offline: Boolean = false) {
    val items get() = Ledger.items(kept.items, ops)
    val accounts get() = Ledger.accounts(kept, ops)
    val waiting get() = ops.count { it.problem.isEmpty() }
    val refused get() = ops.filter { it.problem.isNotEmpty() }
    /** The newest tags and accounts used, for the add screen. */
    val lastAccount get() = items.firstOrNull { it.type == "expense" }?.account_uid
}

class Purse private constructor(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = File(context.filesDir, "ledger.json")
    private val queue = File(context.filesDir, "pending.json")
    private val network = Mutex()
    private val _state = MutableStateFlow(PurseState(
        runCatching { json.decodeFromString(Kept.serializer(), cache.readText()) }.getOrDefault(Kept()),
        runCatching { json.decodeFromString(ListSerializer(Op.serializer()), queue.readText()) }.getOrDefault(emptyList())))
    val state = _state.asStateFlow()

    /** Written before anything else happens, so a change survives the app being closed. */
    @Synchronized
    private fun ops(change: (List<Op>) -> List<Op>) {
        val next = change(_state.value.ops)
        val part = File(queue.path + ".part")
        part.writeText(json.encodeToString(ListSerializer(Op.serializer()), next))
        part.renameTo(queue)
        _state.update { it.copy(ops = next) }
    }

    private fun queue(kind: Op.Kind, money: Money) {
        ops { now ->
            // A refused change is replaced by what the user does next with the same entry.
            val refused = now.any { it.money.uid == money.uid && it.problem.isNotEmpty() }
            val onServer = _state.value.kept.items.any { it.uid == money.uid }
            val rest = if (refused) now.filterNot { it.money.uid == money.uid } else now
            rest + Op(UUID.randomUUID().toString(), if (refused && !onServer && kind == Op.Kind.Change) Op.Kind.Add else kind, money)
        }
        refreshWidgets(context)
        sendLater()
    }

    fun add(money: Money) = queue(Op.Kind.Add, money)
    fun change(money: Money) = queue(Op.Kind.Change, money)
    fun delete(money: Money) = queue(Op.Kind.Delete, money)
    fun forget(op: Op) { ops { now -> now.filterNot { it.id == op.id } }; refreshWidgets(context) }

    /** Sends even when the app is closed, as soon as there is a network. */
    private fun sendLater() {
        val work = OneTimeWorkRequestBuilder<SendWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork("send", ExistingWorkPolicy.APPEND_OR_REPLACE, work)
    }

    /** Sends what waits, then reads the server. Returns false when the server could not be reached. */
    suspend fun sync(): Boolean = network.withLock {
        val connection = ConnectionStore(context).load() ?: return true
        val client = CurodavClient(connection)
        _state.update { it.copy(syncing = true) }
        try {
            send(client)
            val since = LocalDate.now().minusMonths(12).withDayOfMonth(1).toString()
            val kept = Kept(client.moneyOverview(), client.money(since), since, System.currentTimeMillis())
            withContext(Dispatchers.IO) { cache.writeText(json.encodeToString(Kept.serializer(), kept)) }
            _state.update { it.copy(kept = kept, offline = false) }
            // What arrived is now part of the kept copy.
            ops { now -> now.filterNot { it.id in sent }.also { sent.clear() } }
            refreshWidgets(context)
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _state.update { it.copy(offline = e is java.io.IOException) }
            if (e is java.io.IOException) false else throw e
        } finally {
            _state.update { it.copy(syncing = false) }
            client.close()
        }
    }

    /** Changes the server has taken, kept in the queue until the copy that holds them has been read. */
    private val sent = mutableSetOf<String>()

    private suspend fun send(client: CurodavClient) {
        while (true) {
            val op = _state.value.ops.firstOrNull { it.problem.isEmpty() && it.id !in sent } ?: return
            try {
                when (op.kind) {
                    Op.Kind.Add -> client.addMoney(op.money)
                    Op.Kind.Change -> client.changeMoney(op.money)
                    Op.Kind.Delete -> client.deleteMoney(op.money.uid)
                }
                sent += op.id
            } catch (e: ApiException) {
                // The server's own troubles and a lost token are tried again later; a refused entry is shown to the user.
                if (e.status >= 500 || e.status == 401 || e.status == 403 || e.status == 429) throw e
                ops { now -> now.map { if (it.id == op.id) it.copy(problem = reason(e)) else it } }
            }
        }
    }

    suspend fun post(row: ScheduledMoney) {
        val connection = ConnectionStore(context).load() ?: return
        val client = CurodavClient(connection)
        try { network.withLock { client.postScheduled(row) } } finally { client.close() }
        sync()
    }

    fun clear() {
        WorkManager.getInstance(context).cancelAllWork()
        cache.delete(); queue.delete(); sent.clear()
        _state.value = PurseState()
        refreshWidgets(context)
    }

    companion object {
        fun reason(e: ApiException): String = Regex("\"message\"\\s*:\\s*\"([^\"]+)\"").find(e.message.orEmpty())?.groupValues?.get(1) ?: "The server refused it"

        @Volatile private var one: Purse? = null
        fun get(context: Context): Purse = one ?: synchronized(this) { one ?: Purse(context.applicationContext).also { one = it } }
    }
}

class SendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        if (Purse.get(applicationContext).sync()) Result.success() else Result.retry()
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure()
    }
}
