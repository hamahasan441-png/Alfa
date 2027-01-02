package org.alfa.mobile

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

internal data class Project(val id: String, val name: String) {
    fun title(l: Lang) = if (id == "default") l.of(name, "Main files") else name
}
internal val DEFAULT_PROJECT = Project("default", "فایلە سەرەکییەکان")
internal const val MAX_PROJECTS = 12

internal data class Workspace(val active: Project, val projects: List<Project>, val files: LibraryState)
internal data class ProjectExport(val files: List<ProjectFile>, val bytes: ByteArray, val approval: String)

// Only generated IDs are filesystem components. Keep the original private
// library at its existing location and give each new project its own library.
internal class ProjectStore(private val root: File) {
    private val projects = File(root, "projects")
    private val selected = File(projects, "selected")
    /** The files of every project and chat that are not text. */
    val papers = Papers(File(root, "papers"))

    /** A project by its ID, or the original files when it no longer exists. */
    fun find(id: String): Project = state().projects.find { it.id == id } ?: DEFAULT_PROJECT

    fun library(project: Project): Library {
        if (project == DEFAULT_PROJECT) return Library(File(root, "library"))
        require(UUID.fromString(project.id).toString() == project.id)
        return Library(File(projects, project.id), project = true)
    }

    fun state(): Workspace = synchronized(Library.mutex) {
        check(projects.isDirectory || projects.mkdirs())
        val folders = checkNotNull(projects.listFiles()).filter { it.isDirectory }
        val saved = folders.mapNotNull { dir ->
            if (dir.name.startsWith("stage-") || dir.name.startsWith("removed-")) {
                // Incomplete imports and completed removals are never exposed.
                dir.deleteRecursively()
                null
            } else Project(dir.name, File(dir, "title").readText())
        }.sortedBy { it.name }
        val id = if (selected.isFile) selected.readText() else null
        val active = saved.find { it.id == id } ?: DEFAULT_PROJECT
        Workspace(active, listOf(DEFAULT_PROJECT) + saved, library(active).state())
    }

    private fun current(expected: Project): Workspace {
        val workspace = state()
        check(workspace.active == expected && workspace.files.pending == null)
        return workspace
    }

    fun select(from: Project, to: Project) = synchronized(Library.mutex) {
        require(to in current(from).projects)
        replace(selected, to.id)
    }

    fun create(from: Project, name: String, files: List<ProjectFile>, checkCancelled: () -> Unit = {}) =
        synchronized(Library.mutex) {
            val existing = current(from).projects
            require(existing.size <= MAX_PROJECTS)
            checkSegment(name)
            require(name.toByteArray().size <= 80 && Charsets.UTF_8.newEncoder().canEncode(name))
            require(existing.none { pathKey(it.name) == pathKey(name) })
            if (files.isNotEmpty()) validateProject(files, export = false)
            val id = UUID.randomUUID().toString()
            val stage = File(projects, "stage-$id")
            check(stage.mkdir())
            try {
                replace(File(stage, "title"), name)
                val library = Library(stage, project = true)
                for (file in files) {
                    checkCancelled()
                    library.save(file.path, file.text)
                }
                checkCancelled()
                Files.move(stage.toPath(), File(projects, id).toPath(), StandardCopyOption.ATOMIC_MOVE)
                replace(selected, id)
            } finally {
                if (stage.exists()) stage.deleteRecursively()
            }
        }

    fun remove(expected: Workspace) = synchronized(Library.mutex) {
        val project = expected.active
        require(project != DEFAULT_PROJECT)
        check(current(project).files == expected.files)
        val removed = File(projects, "removed-${project.id}")
        Files.move(File(projects, project.id).toPath(), removed.toPath(), StandardCopyOption.ATOMIC_MOVE)
        // The missing selection now resolves to the original library.
        check(removed.deleteRecursively())
    }

    fun snapshot(project: Project, approved: String? = null): ProjectExport = synchronized(Library.mutex) {
        val entries = current(project).files.entries
        // Refuse a different project or changed versions before reading any document.
        val versions = project.id + ":" + entries.joinToString(",") { it.id } + ":"
        check(approved == null || approved.startsWith(versions))
        val library = library(project)
        val files = entries.map { ProjectFile(it.path, library.open(it)) }
        val bytes = encodeProject(files, papers::bytes)
        val digest = MessageDigest.getInstance("SHA-256")
        val token = versions + digest.digest(bytes).joinToString("") { "%02x".format(it) }
        check(approved == null || token == approved)
        ProjectExport(files, bytes, token)
    }
}
