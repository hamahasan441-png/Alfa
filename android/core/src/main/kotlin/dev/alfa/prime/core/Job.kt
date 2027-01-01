package dev.alfa.prime.core

enum class State { NEW, PLANNING, RUNNING, STAGED, VERIFYING, WAITING, EXPORTING, PAUSED, RECONCILE, SUCCEEDED, FAILED, CANCELLED;
    val terminal get() = this == SUCCEEDED || this == FAILED || this == CANCELLED

    /** spec/contracts.md, section 3. A stop or a lost process may also move any
     *  unfinished state to PAUSED, RECONCILE or CANCELLED ("interruption"). */
    fun allows(to: State): Boolean = !terminal && (to in listOf(PAUSED, RECONCILE, CANCELLED) || to in when (this) {
        NEW -> setOf(PLANNING)
        PLANNING -> setOf(RUNNING, WAITING, FAILED)
        RUNNING -> setOf(STAGED, VERIFYING, WAITING, FAILED)
        STAGED -> setOf(VERIFYING, RUNNING, WAITING)
        VERIFYING -> setOf(WAITING, EXPORTING, RUNNING, SUCCEEDED, FAILED)
        WAITING -> setOf(RUNNING, STAGED, VERIFYING, EXPORTING, PLANNING)
        EXPORTING -> setOf(VERIFYING, FAILED, WAITING)
        PAUSED -> setOf(PLANNING, RUNNING, WAITING)
        RECONCILE -> setOf(VERIFYING, WAITING, FAILED)
        else -> emptySet()
    })
}

/** What was understood from the user's words, frozen before the first step. */
data class Goal(
    val version: Long, val text: String, val language: String, val type: String, val site: SiteSpec? = null, val zip: Boolean = false,
    val restrictions: List<String> = emptyList(), val requirements: List<String> = emptyList(), val waitFirst: Boolean = false, val need: String = "",
)

/** [waiting]: what the user is asked — "start", "preview", "export", "reconcile". */
data class Job(
    val id: String, val project: String, val goal: Goal, val profile: String, val state: State = State.NEW, val generation: Long = 0, val events: Long = 0,
    val waiting: String? = null, val reason: String = "", val snapshot: String? = null, val answer: String = "", val parent: String? = null,
    val proposals: Int = 0, val outputTokens: Int = 0, val activeMs: Long = 0, val createdAt: Long = 0, val updatedAt: Long = 0, val stopRequested: Boolean = false,
)

data class Snapshot(val id: String, val project: String, val revision: String, val job: String, val digest: String, val files: Map<String, String>, val createdAt: Long)
data class Grant(val id: String, val project: String, val job: String, val verb: String, val digest: String, val destination: String, val expiresAt: Long, val uses: Int)
enum class OpState { PREPARED, IN_FLIGHT, VERIFIED, FAILED, UNCERTAIN }
data class Operation(val id: String, val job: String, val goalVersion: Long, val requirement: String, val verb: String, val digest: String, val destination: String, val state: OpState, val detail: String = "", val updatedAt: Long = 0)
data class Evidence(val job: String, val goalVersion: Long, val requirement: String, val revision: String, val run: String, val ok: Boolean, val detail: String, val at: Long)
/** An answered proposal: the same request again gets the same answer, once. */
data class Receipt(val job: String, val generation: Long, val proposal: String, val bodyDigest: String, val result: String?)
data class Event(val job: String, val index: Long, val type: String, val detail: String, val at: Long)

/** The durable record. Everything inside one [tx] is kept or nothing is. */
interface Store {
    fun <T> tx(block: Tx.() -> T): T
    interface Tx {
        fun job(id: String): Job?
        fun put(job: Job)
        fun open(): List<Job>
        fun history(project: String, limit: Int): List<Job>
        fun add(event: Event)
        fun snapshot(id: String): Snapshot?
        fun latest(project: String): Snapshot?
        fun put(snapshot: Snapshot)
        fun grant(id: String): Grant?
        fun grants(job: String): List<Grant>
        fun put(grant: Grant)
        fun operation(id: String): Operation?
        fun operations(job: String): List<Operation>
        fun put(operation: Operation)
        fun evidence(job: String): List<Evidence>
        fun put(evidence: Evidence)
        fun receipt(job: String, generation: Long, proposal: String): Receipt?
        fun put(receipt: Receipt)
    }
}

/** Files by digest, private to the app. */
interface Blobs { fun put(bytes: ByteArray): String; fun get(digest: String): ByteArray }

/** The script engine: one message in, a stream of length-prefixed messages out. */
interface EnginePort : AutoCloseable { fun understand(text: String): String; fun step(frame: ByteArray): ByteArray }

/** One answer of the model. [stop]: "stop", "length" or "error". */
data class ModelAnswer(val stop: String, val outputTokens: Int, val error: String = "")
interface ModelPort {
    val profile: String
    val schemas: Set<String>
    fun answer(messages: List<Pair<String, String>>, schema: String, items: Int, maxOutput: Int, onText: (String) -> Unit): ModelAnswer
    /** Forgets an earlier [stop]. Called once, before a job's first question. */
    fun ready() {}
    /** From any thread; [answer] returns soon after. */
    fun stop()
}

/** A place the user picked with the system's own dialog. */
interface ExportPort {
    /** Size of what is there, 0 for a new empty document, null when it cannot be read. */
    fun size(destination: String): Long?
    fun write(destination: String, bytes: ByteArray)
    fun read(destination: String): ByteArray
}

class InMemoryStore : Store {
    private val jobs = LinkedHashMap<String, Job>(); val events = ArrayList<Event>(); private val snaps = LinkedHashMap<String, Snapshot>()
    private val grants = LinkedHashMap<String, Grant>(); private val ops = LinkedHashMap<String, Operation>(); private val proofs = LinkedHashMap<List<Any>, Evidence>(); private val receipts = HashMap<List<Any>, Receipt>()
    private val face = object : Store.Tx {
        override fun job(id: String) = jobs[id]
        override fun put(job: Job) { jobs[job.id] = job }
        override fun open() = jobs.values.filter { !it.state.terminal }
        override fun history(project: String, limit: Int) = jobs.values.filter { it.project == project }.takeLast(limit)
        override fun add(event: Event) { check(events.none { it.job == event.job && it.index == event.index }); events += event }
        override fun snapshot(id: String) = snaps[id]
        override fun latest(project: String) = snaps.values.lastOrNull { it.project == project }
        override fun put(snapshot: Snapshot) { check(snaps.values.none { it.project == snapshot.project && it.revision == snapshot.revision }); snaps[snapshot.id] = snapshot }
        override fun grant(id: String) = grants[id]
        override fun grants(job: String) = grants.values.filter { it.job == job }
        override fun put(grant: Grant) { grants[grant.id] = grant }
        override fun operation(id: String) = ops[id]
        override fun operations(job: String) = ops.values.filter { it.job == job }
        override fun put(operation: Operation) { ops[operation.id] = operation }
        override fun evidence(job: String) = proofs.values.filter { it.job == job }
        override fun put(evidence: Evidence) { proofs[listOf(evidence.job, evidence.goalVersion, evidence.requirement, evidence.revision, evidence.run)] = evidence }
        override fun receipt(job: String, generation: Long, proposal: String) = receipts[listOf(job, generation, proposal)]
        override fun put(receipt: Receipt) { receipts[listOf(receipt.job, receipt.generation, receipt.proposal)] = receipt }
    }
    @Synchronized override fun <T> tx(block: Store.Tx.() -> T): T = face.block()
}
class InMemoryBlobs : Blobs { val all = HashMap<String, ByteArray>(); override fun put(bytes: ByteArray) = Digest.of(bytes).also { all[it] = bytes }; override fun get(digest: String) = all.getValue(digest) }
