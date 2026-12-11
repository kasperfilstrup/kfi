package app.shufflefit

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Keeps a plain JSON copy of the user's data in a folder they choose (for example a Google Drive folder, which the
 * Drive app then syncs). The app itself never touches the network.
 *
 * File format versioning: every file carries `schema`. To change the format, bump [SCHEMA] and add one function to
 * [migrations] that upgrades a parsed file from the previous schema in place. Old files then keep restoring forever.
 * Never rename or reuse an exercise id: backups refer to exercises by id.
 */
object Backup {
    const val SCHEMA = 1
    const val FILE = "shufflefit-backup.json"
    private const val FORMAT = "shufflefit-backup"
    private const val MAX_BYTES = 16 * 1024 * 1024

    /** migrations[0] upgrades schema 1 to 2, migrations[1] upgrades 2 to 3, and so on. */
    private val migrations: List<(JSONObject) -> Unit> = emptyList()

    class BackupException(message: String) : Exception(message)

    class Parsed(
        val schema: Int, val appVersion: String, val exportedAt: Long,
        val settings: Config, val history: List<HistoryEntry>, val favourites: List<Favourite>,
        val lastPlan: List<ItemRef>, val dismissedFlags: Set<String>,
    )

    // ---- file contents
    fun toJson(st: AppState): String = JSONObject()
        .put("format", FORMAT)
        .put("schema", SCHEMA)
        .put("appVersion", st.appCtx.packageManager.getPackageInfo(st.appCtx.packageName, 0).versionName ?: "")
        .put("exportedAt", System.currentTimeMillis())
        .put("settings", st.cfg.toJson())
        .put("history", JSONArray().also { a -> st.history.forEach { a.put(it.toJson()) } })
        .put("favourites", st.favouritesJson())
        .put("lastPlan", refsToJson(st.lastPlan))
        .put("dismissedFlags", JSONArray(st.dismissedFlags.toList()))
        .toString(1)

    fun parse(text: String): Parsed {
        val o = try { JSONObject(text) } catch (_: Exception) { throw BackupException("That file is not a ShuffleFit backup.") }
        if (o.optString("format") != FORMAT) throw BackupException("That file is not a ShuffleFit backup.")
        var v = o.optInt("schema", 0)
        if (v < 1) throw BackupException("That backup file is damaged.")
        if (v > SCHEMA) throw BackupException("That backup was made by a newer version of the app. Update the app and try again.")
        while (v < SCHEMA) { migrations[v - 1](o); v++; o.put("schema", v) }

        val hist = o.optJSONArray("history")
        val history = if (hist == null) emptyList() else (0 until minOf(hist.length(), 200_000)).mapNotNull { i -> hist.optJSONObject(i)?.let(::historyFromJson) }
        val favs = o.optJSONArray("favourites")
        val favourites = if (favs == null) emptyList() else (0 until minOf(favs.length(), 500)).mapNotNull { i ->
            val f = favs.optJSONObject(i) ?: return@mapNotNull null
            val items = refsFromJson(f.optJSONArray("items"))
            if (items.isEmpty()) null else Favourite(f.optLong("id", System.currentTimeMillis() + i), f.optString("name", "My workout").take(40), items)
        }
        val dismissed = o.optJSONArray("dismissedFlags")
        return Parsed(
            v, o.optString("appVersion", ""), o.optLong("exportedAt", 0L),
            Config.fromJson(o.optJSONObject("settings") ?: JSONObject()),
            history.sortedBy { it.ts }, favourites,
            refsFromJson(o.optJSONArray("lastPlan")),
            if (dismissed == null) emptySet() else (0 until minOf(dismissed.length(), 2000)).map { dismissed.optString(it) }.filter { it.isNotBlank() && it.length <= 64 }.toSet(),
        )
    }

    // ---- reading and writing through the system file picker's folder access (no storage permission, no network)
    private fun dirDoc(tree: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun findFile(ctx: Context, tree: Uri): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        ctx.contentResolver.query(
            children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == FILE) return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
            }
        }
        return null
    }

    /** The backup text in the folder, or null if there is none yet. Throws if the folder can't be read. */
    fun read(ctx: Context, tree: Uri): String? {
        val file = findFile(ctx, tree) ?: return null
        val bytes = ctx.contentResolver.openInputStream(file)?.use { it.readBytes() } ?: throw BackupException("Couldn't read the backup file.")
        if (bytes.size > MAX_BYTES) throw BackupException("That backup file is too large.")
        return bytes.toString(Charsets.UTF_8)
    }

    fun write(ctx: Context, tree: Uri, text: String) {
        val cr = ctx.contentResolver
        val existing = findFile(ctx, tree)
        val target = existing ?: DocumentsContract.createDocument(cr, dirDoc(tree), "application/json", FILE)
            ?: throw BackupException("Couldn't create the backup file in that folder.")
        try {
            cr.openOutputStream(target, "wt")?.use { it.write(text.toByteArray()) } ?: throw BackupException("Couldn't write to the backup file.")
        } catch (e: Exception) {
            // Some providers don't support truncating writes: replace the file instead.
            if (existing == null) throw e
            DocumentsContract.deleteDocument(cr, existing)
            val fresh = DocumentsContract.createDocument(cr, dirDoc(tree), "application/json", FILE)
                ?: throw BackupException("Couldn't create the backup file in that folder.")
            cr.openOutputStream(fresh)?.use { it.write(text.toByteArray()) }
        }
        // Read it back so a half-written file is noticed straight away.
        val back = read(ctx, tree) ?: throw BackupException("The backup file disappeared after writing.")
        parse(back)
    }

    fun folderName(ctx: Context, tree: Uri): String = try {
        ctx.contentResolver.query(dirDoc(tree), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Backup folder"
    } catch (_: Exception) { "Backup folder" }

    /** Remembers the chosen folder across restarts. */
    fun keepAccess(ctx: Context, tree: Uri) {
        ctx.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    fun hasAccess(ctx: Context, tree: Uri): Boolean =
        ctx.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission && it.isWritePermission }

    // ---- automatic backups: shortly after something changes
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.IO)
    private var queued = false
    private val run = Runnable { queued = false; backUpNow() }

    /** Call whenever saved data changes. Writes the backup a few seconds later, so rapid changes (slider drags) become one write. */
    fun markDirty() {
        if (App.stateOrNull()?.backupUri == null) return
        handler.removeCallbacks(run)
        queued = true
        handler.postDelayed(run, 4000)
    }

    /** Writes any pending backup right away, e.g. when the app is closed. */
    fun flush() {
        if (!queued) return
        handler.removeCallbacks(run)
        queued = false
        backUpNow()
    }

    fun backUpNow() {
        val st = App.stateOrNull() ?: return
        val uri = st.backupUri?.let(Uri::parse) ?: return
        val ctx = st.appCtx
        if (!hasAccess(ctx, uri)) { st.noteBackup(false, "The backup folder is no longer available. Choose it again."); return }
        val text = toJson(st) // snapshot on the main thread, write elsewhere
        scope.launch {
            val err = try { write(ctx, uri, text); null } catch (e: Exception) { e.message ?: "Backup failed." }
            handler.post { st.noteBackup(err == null, err) }
        }
    }
}
