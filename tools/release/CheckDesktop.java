import androidx.sqlite.driver.bundled.BundledSQLiteDriver;
import com.lalilu.lmedia.TaglibWrapper;
import com.lalilu.lmedia.domain.model.Metadata;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import javax.sound.sampled.*;

// Run against the packaged, shrunk jars. A normal JVM test misses JNI name changes.
class CheckDesktop {
    public static void main(String[] args) throws ReflectiveOperationException, IOException {
        var database = new BundledSQLiteDriver().open(":memory:");
        database.close();
        System.out.println("Packaged SQLite driver opened and closed a database.");
        // Exercise JNI construction of Metadata with a real Unicode path.
        var wav = Files.createTempFile("音乐 #", ".wav");
        try (var silence = new AudioInputStream(new ByteArrayInputStream(new byte[16000]),
                new AudioFormat(8000, 16, 1, true, false), 8000)) {
            AudioSystem.write(silence, AudioFileFormat.Type.WAVE, wav.toFile());
            var tags = (Metadata) TaglibWrapper.INSTANCE.readMetadataWithPath(wav.toString(), null);
            if (tags == null || tags.getDuration() != 1000L) throw new AssertionError("Packaged TagLib scan failed");
            System.out.println("Packaged TagLib read a 1 s WAV.");
        } finally {
            Files.deleteIfExists(wav);
        }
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
