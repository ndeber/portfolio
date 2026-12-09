import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.io.File;
import javax.imageio.ImageIO;

class VersionedSplash
{
    public static void main(String[] args) throws Exception
    {
        var image = ImageIO.read(new File(args[0]));
        var graphics = image.createGraphics();
        try
        {
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
            graphics.setColor(new Color(0x493166));
            graphics.drawString(args[2], 183, 177);
        }
        finally
        {
            graphics.dispose();
        }
        if (!ImageIO.write(image, "bmp", new File(args[1])))
            throw new IllegalStateException("BMP writer unavailable");
    }
}
