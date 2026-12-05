import dev.xavier.stein.loader.api.Render;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import com.mumfrey.liteloader.gl.GL;

/** CPU font commands rendered through the Stein drawing API. */
public final class Svg7Graphics {
    private static final TreeMap<Integer, Font> fonts = new TreeMap<Integer, Font>();
    private static int next = 1;
    private static int editing;

    private Svg7Graphics() {}

    public static int legacy(int[] widths, Object texture) {
        Font font = new Font(widths.clone(), false);
        for (int code = 0; code < 32; code++) {
            int extra = (code >> 3 & 1) * 85;
            int r = (code >> 2 & 1) * 170 + extra;
            int g = (code >> 1 & 1) * 170 + extra;
            int b = (code & 1) * 170 + extra;
            if (code == 6) r += 85;
            if (code >= 16) { r /= 4; g /= 4; b /= 4; }
            font.colors[code] = new float[]{r / 255f, g / 255f, b / 255f};
        }
        font.texture = texture.toString();
        return register(font, 288);
    }

    public static int editor(int width, Object texture) {
        int[] widths = new int[256];
        Arrays.fill(widths, width);
        Font font = new Font(widths, true);
        font.colors[1] = new float[]{.5f, .5f, 1f};
        font.colors[2] = new float[]{.4f, .2f, 0f};
        font.colors[3] = new float[]{1f, 1f, 1f};
        font.colors[4] = new float[]{0f, .5f, 0f};
        font.colors[5] = new float[]{.5f, 0f, 0f};
        font.colors[6] = new float[]{0f, 0f, .5f};
        font.colors[7] = new float[]{.5f, 0f, .5f};
        font.colors[8] = new float[]{0f, .3f, .3f};
        font.texture = texture.toString();
        return register(font, 265);
    }

    private static int register(Font font, int count) {
        int base = next;
        next += count;
        font.base = base;
        font.count = count;
        fonts.put(base, font);
        return base;
    }

    private static Font font(int id) {
        Map.Entry<Integer, Font> entry = fonts.floorEntry(id);
        if (entry == null || id >= entry.getKey() + entry.getValue().count)
            throw new IllegalArgumentException("Unknown Macros font command: " + id);
        return entry.getValue();
    }

    // The text editor updates its normal text color with this old list API.
    public static void begin(int id, int mode) {
        if (editing != 0 || mode != 4864 || id - font(id).base != 259)
            throw new IllegalArgumentException("Unexpected Macros color command");
        editing = id;
    }

    public static void end() { editing = 0; }

    public static void color3f(float r, float g, float b) {
        if (editing != 0) font(editing).colors[3] = new float[]{r, g, b};
        else Svg7Draw.color(r, g, b, 1);
    }

    public static void draw(IntBuffer commands) {
        for (int i = commands.position(); i < commands.limit(); i++) {
            int id = commands.get(i);
            Font font = font(id);
            int offset = id - font.base;
            if (offset < 256) {
                float u = (offset % 16) / 16f, v = (offset / 16) / 16f;
                Render.image(font.texture, 0, 0, 7.99f, 7.99f, u, v,
                    u + 7.99f / 128, v + 7.99f / 128, Svg7Draw.color);
                GL.glTranslatef(font.widths[offset], 0, 0);
            } else if (font.editor && offset == 256) {
                Render.rect(-1, -1, font.widths[0] + 1, 10, 0xff595959);
                Svg7Draw.color(.6f, .6f, .6f, 1);
            } else {
                float[] rgb = font.colors[offset - 256];
                Svg7Draw.color(rgb[0], rgb[1], rgb[2], 1);
            }
        }
    }

    private static final class Font {
        final int[] widths;
        final boolean editor;
        final float[][] colors = new float[32][];
        int base, count;
        String texture;
        Font(int[] widths, boolean editor) { this.widths = widths; this.editor = editor; }
    }

}
