package app.wikaiwalk.core.share

class FakeBackupFolder : BackupFolder {
    val files = sortedMapOf<String, String>()
    var isThere = true
    var isFull = false

    override fun names() = if (isThere) files.keys.toList() else null

    override fun write(name: String, text: String): Boolean {
        if (!isThere || isFull) return false
        files[name] = text
        return true
    }

    override fun delete(name: String) {
        files.remove(name)
    }
}
