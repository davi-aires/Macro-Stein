import dev.xavier.stein.loader.api.Blend;
import dev.xavier.stein.loader.api.Mesh;
import dev.xavier.stein.loader.api.Render;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

public final class Svg7Draw {
    private static final Svg7Draw INSTANCE = new Svg7Draw();
    private static final ArrayDeque<State> STATES = new ArrayDeque<>();
    private static final Map<String, Render.Texture> SKINS = new HashMap<>();
    static int color = -1;
    private static String texture;
    private static boolean invert;
    private static float lineWidth = 1;
    private final Vertices vertices = new Vertices();

    public static ByteBuffer bytes(int count) { return ByteBuffer.allocateDirect(count); }
    public static java.nio.IntBuffer ints(int count) { return bytes(count * 4).order(java.nio.ByteOrder.nativeOrder()).asIntBuffer(); }
    public static Svg7Draw a() { return INSTANCE; }
    public Vertices c() { return vertices; }
    public void b() { vertices.draw(); }
    public static void bind(Object resource) { texture = resource.toString(); }
    public static void color(float r, float g, float b, float a) { color = argb(r, g, b, a); }
    private static int channel(float value) { return Math.round(Math.max(0, Math.min(1, value)) * 255); }
    private static int argb(float r, float g, float b, float a) {
        return channel(a) << 24 | channel(r) << 16 | channel(g) << 8 | channel(b);
    }
    public static void glTranslatef(float x, float y, float z) { Render.translate(x, y); }
    public static void glScalef(float x, float y, float z) { Render.scale(x); }
    public static void glRotatef(float angle, float x, float y, float z) { Render.rotate(z < 0 ? -angle : angle); }
    public static void glPushMatrix() { Render.push(); }
    public static void glPopMatrix() { Render.pop(); }
    public static void glColor4f(float r, float g, float b, float a) { color(r, g, b, a); }
    public static void glLineWidth(float width) { lineWidth = width; }
    public static void glEnableColorLogic() { invert = true; }
    public static void glDisableColorLogic() { invert = false; }
    public static void glLogicOp(int opcode) {}
    public static void glPushAttrib(int mask) { STATES.push(new State(color, texture, invert, lineWidth)); }
    public static void glPopAttrib() {
        State state = STATES.pop();
        color = state.color; texture = state.texture; invert = state.invert; lineWidth = state.lineWidth;
    }
    public static void rect(int left, int top, int right, int bottom, int argb) {
        int x = Math.min(left, right), y = Math.min(top, bottom);
        draw(() -> Render.rect(x, y, Math.abs(right-left), Math.abs(bottom-top), argb));
    }
    private static void draw(Runnable action) {
        if (invert) Render.blend(Blend.INVERT, action); else action.run();
    }
    public static void glEnableClipping(int left, int right, int top, int bottom) {
        // The legacy keyboard uses two negative vertical bounds to disable clipping.
        if (top < 0 && bottom < 0) {
            Render.unclip();
            return;
        }
        clipBounds(left, right, top, bottom);
    }
    public static void glEnableVerticalClipping(int top, int bottom) {
        clipBounds(0, Render.guiWidth(), top, Math.min(bottom, Render.guiHeight()));
    }
    private static void clipBounds(int left, int right, int top, int bottom) {
        int x = Math.max(0, left), y = Math.max(0, top);
        int maxX = Render.guiWidth(), maxY = Render.guiHeight();
        int endX = right < 0 ? maxX : Math.min(right, maxX);
        int endY = bottom < 0 ? maxY : Math.min(bottom, maxY);
        Render.clip(x, y, Math.max(0, endX - x), Math.max(0, endY - y));
    }
    public static void glDisableClipping() { Render.unclip(); }
    public static void uploadSkin(int target, int level, int x, int y, int w, int h, int format, int type, ByteBuffer rgba) {
        if (texture == null) return;
        Render.Texture atlas = SKINS.computeIfAbsent(texture, key -> Render.texture(256, 256));
        int[] pixels = new int[w*h];
        ByteBuffer bytes = rgba.duplicate();
        for (int i = 0; i < pixels.length; i++) {
            int r = bytes.get() & 255, g = bytes.get() & 255, b = bytes.get() & 255, a = bytes.get() & 255;
            pixels[i] = a << 24 | r << 16 | g << 8 | b;
        }
        atlas.set(x, y, w, h, pixels, 0);
    }
    private static final class State {
        final int color;
        final String texture;
        final boolean invert;
        final float lineWidth;
        State(int color, String texture, boolean invert, float lineWidth) {
            this.color = color; this.texture = texture; this.invert = invert; this.lineWidth = lineWidth;
        }
    }
    public enum Format {
        e(false, false), f(false, true), g(true, false), i(true, true);
        final boolean uv, rgba;
        Format(boolean uv, boolean rgba) { this.uv = uv; this.rgba = rgba; }
    }
    public static final class Vertices {
        private Mesh.Builder builder;
        private Format format;
        private int mode, tint, count;
        private double x, y, z, previousX, previousY;
        private float u, v;
        public void a(int mode, Format format) {
            this.mode = mode; this.format = format; count = 0;
            if (mode == 1 || mode == 3) return;
            Mesh.Primitive primitive;
            switch (mode) {
                case 4: primitive = Mesh.Primitive.TRIANGLES; break;
                case 5: primitive = Mesh.Primitive.TRIANGLE_STRIP; break;
                case 6: primitive = Mesh.Primitive.TRIANGLE_FAN; break;
                case 7: primitive = Mesh.Primitive.QUADS; break;
                default: throw new IllegalArgumentException("Unexpected Macros primitive: " + mode);
            }
            builder = Mesh.builder(primitive, format.uv ? Mesh.Format.TEXTURE_COLOR : Mesh.Format.COLOR);
        }
        public Vertices b(double x, double y, double z) {
            this.x = x; this.y = y; this.z = z; tint = color; return this;
        }
        public Vertices a(double u, double v) { this.u = (float)u; this.v = (float)v; return this; }
        public Vertices a(float r, float g, float b, float a) { tint = argb(r,g,b,a); return this; }
        public void d() {
            if (mode == 1 || mode == 3) {
                if (count > 0 && (mode == 3 || count % 2 == 1))
                    Render.line((float)previousX, (float)previousY, (float)x, (float)y, lineWidth, tint);
                previousX = x; previousY = y;
            } else {
                builder.vertex(x, y, z).color(tint);
                if (format.uv) builder.uv(u, v);
            }
            count++;
        }
        void draw() {
            if (mode == 1 || mode == 3 || count == 0) return;
            Mesh mesh = builder.build();
            try {
                Svg7Draw.draw(() -> {
                    Render.Texture skin = SKINS.get(texture);
                    if (!format.uv) Render.mesh(mesh);
                    else if (skin != null) Render.mesh(mesh, skin);
                    else if (texture != null) Render.mesh(mesh, texture);
                });
            } finally { mesh.release(); }
        }
    }
}
