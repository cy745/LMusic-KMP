// Regenerate the desktop assets from the unmasked store icon, from the repository root:
// java -Djava.awt.headless=true tools/release/DesktopIcons.java
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import javax.imageio.ImageIO;

class DesktopIcons {
    static final Path DIR = Path.of("composeApp/src/main/resources/icons");

    static byte[] png(BufferedImage source, int size, int inset) throws IOException {
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        int side = size - 2 * inset;
        int diameter = Math.round(side * .44f);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.fillRoundRect(inset, inset, side, side, diameter, diameter);
        g.setComposite(AlphaComposite.SrcIn);
        g.drawImage(source.getScaledInstance(side, side, Image.SCALE_AREA_AVERAGING), inset, inset, null);
        g.dispose();
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    public static void main(String[] args) throws IOException {
        var source = ImageIO.read(new File("iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/app-icon-1024.png"));
        Files.write(DIR.resolve("icon-desktop-512.png"), png(source, 512, 0));

        // PNG-backed ICO. The 256-pixel entry encodes its dimensions as zero.
        int[] sizes = {16, 20, 24, 32, 40, 48, 64, 128, 256};
        var header = ByteBuffer.allocate(6 + sizes.length * 16).order(ByteOrder.LITTLE_ENDIAN);
        header.putShort((short)0).putShort((short)1).putShort((short)sizes.length);
        var data = new ByteArrayOutputStream();
        for (int size : sizes) {
            byte[] frame = png(source, size, 0);
            header.put((byte)size).put((byte)size).putShort((short)0).putShort((short)1).putShort((short)32);
            header.putInt(frame.length).putInt(header.capacity() + data.size());
            data.write(frame);
        }
        try (var out = Files.newOutputStream(DIR.resolve("icon-windows.ico"))) {
            out.write(header.array());
            data.writeTo(out);
        }

        // Include regular and Retina representations with space around the Dock icon.
        data.reset();
        var chunks = new DataOutputStream(data);
        String[] types = {"icp4", "icp5", "icp6", "ic07", "ic08", "ic09", "ic10", "ic11", "ic12", "ic13", "ic14"};
        int[] pixels = {16, 32, 64, 128, 256, 512, 1024, 32, 64, 256, 512};
        for (int i = 0; i < types.length; i++) {
            byte[] frame = png(source, pixels[i], Math.round(pixels[i] * .1f));
            chunks.writeBytes(types[i]);
            chunks.writeInt(frame.length + 8);
            chunks.write(frame);
        }
        try (var out = new DataOutputStream(Files.newOutputStream(DIR.resolve("icon-mac.icns")))) {
            out.writeBytes("icns");
            out.writeInt(data.size() + 8);
            data.writeTo(out);
        }
    }
}
