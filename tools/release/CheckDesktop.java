import androidx.sqlite.driver.bundled.BundledSQLiteDriver;

// Run against the packaged, shrunk jars. A normal JVM test misses JNI name changes.
class CheckDesktop {
    public static void main(String[] args) {
        var database = new BundledSQLiteDriver().open(":memory:");
        database.close();
        System.out.println("Packaged SQLite driver opened and closed a database.");
    }
}
