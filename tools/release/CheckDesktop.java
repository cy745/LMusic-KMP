import androidx.sqlite.driver.bundled.BundledSQLiteDriver;

// Run against the packaged, shrunk jars. A normal JVM test misses JNI name changes.
class CheckDesktop {
    public static void main(String[] args) throws ReflectiveOperationException {
        var database = new BundledSQLiteDriver().open(":memory:");
        database.close();
        System.out.println("Packaged SQLite driver opened and closed a database.");
        if (System.getProperty("os.name").startsWith("Mac")) {
            // The first native menu proxy initializes these reflective dispatchers.
            Class.forName("net.bytebuddy.description.type.TypeDefinition$Sort");
            // A missing selector can crash MediaPlayer before Java can report an error.
            var classes = CheckDesktop.class.getClassLoader();
            var target = classes.loadClass("com.lalilu.lplayer.notification.MacOSNotification");
            target.getMethod("handleCommand", classes.loadClass("com.lalilu.lplayer.macos.MPRemoteCommandEvent"));
            target.getMethod("onPositionChange", classes.loadClass("com.lalilu.lplayer.macos.MPChangePlaybackPositionCommandEvent"));
            classes.loadClass("com.lalilu.lplayer.menu.MenuClickCallback").getMethod("invoke", classes.loadClass("org.rococoa.ID"));
            System.out.println("Packaged macOS dispatchers and media selectors verified.");
        }
    }
}
