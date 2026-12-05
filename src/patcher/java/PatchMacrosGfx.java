import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

/** Converts font display lists to tessellator commands; the loader stays intact. */
public final class PatchMacrosGfx implements Opcodes {
    public static void main(String[] args) throws Exception {
        int patched = 0;
        try (ZipFile source = new ZipFile(args[0]);
             ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(Paths.get(args[1])))) {
            Enumeration<? extends ZipEntry> entries = source.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                byte[] bytes;
                try (InputStream in = source.getInputStream(entry)) { bytes = read(in); }
                String name = entry.getName();
                if (name.equals("com/mumfrey/liteloader/gl/GL.class")) { bytes = patchGl(bytes); patched++; }
                if (name.equals("net/eq2online/macros/struct/ItemStackInfo.class")) {
                    bytes = patchItemIcons(bytes); patched++;
                }
                if (name.equals("net/eq2online/macros/rendering/FontRendererLegacy.class") ||
                    name.equals("net/eq2online/macros/rendering/FontRendererTextEditor.class")) {
                    bytes = patchFont(bytes); patched++;
                }
                if (name.endsWith(".class")) bytes = migrateDrawing(bytes);
                output.putNextEntry(new ZipEntry(name)); output.write(bytes); output.closeEntry();
            }
            if (patched != 4) throw new IllegalStateException("Expected exactly four graphics classes");
            try (DirectoryStream<Path> helpers = Files.newDirectoryStream(Paths.get(args[2]), "Svg7*.class")) {
                for (Path helper : helpers) {
                    output.putNextEntry(new ZipEntry(helper.getFileName().toString()));
                    output.write(Files.readAllBytes(helper)); output.closeEntry();
                }
            }

        }
        System.out.println("Patched fonts, overlay state and item-selector icons; Stein GFX remains enabled");
    }

    private static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int size;
        while ((size = in.read(buffer)) != -1) out.write(buffer, 0, size);
        return out.toByteArray();
    }

    private static byte[] patchItemIcons(byte[] bytes) {
        ClassNode cls = new ClassNode(); new ClassReader(bytes).accept(cls, 0);
        int replaced = 0;
        for (MethodNode method : cls.methods) {
            if (!method.name.equals("renderIcon") || !method.desc.equals("(Lzx;II)V")) continue;
            method.instructions.clear(); method.tryCatchBlocks.clear(); method.localVariables = null;
            LabelNode done = new LabelNode();
            method.instructions.add(new VarInsnNode(ALOAD, 0));
            method.instructions.add(new JumpInsnNode(IFNULL, done));
            method.instructions.add(new VarInsnNode(ALOAD, 0));
            method.instructions.add(new VarInsnNode(ILOAD, 1));
            method.instructions.add(new VarInsnNode(ILOAD, 2));
            method.instructions.add(new InsnNode(ICONST_0));
            method.instructions.add(new MethodInsnNode(INVOKESTATIC, "dev/xavier/stein/loader/api/Render",
                "item", "(Ljava/lang/Object;IIZ)V", false));
            method.instructions.add(done);
            method.instructions.add(new FrameNode(F_SAME, 0, null, 0, null));
            method.instructions.add(new InsnNode(RETURN));
            replaced++;
        }
        if (replaced != 1) throw new IllegalStateException("Expected one static item-icon renderer");
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cls.accept(writer); return writer.toByteArray();
    }

    private static byte[] patchFont(byte[] bytes) {
        ClassNode cls = new ClassNode(); new ClassReader(bytes).accept(cls, 0);
        boolean legacy = cls.name.endsWith("FontRendererLegacy");
        boolean replaced = false;
        for (MethodNode method : cls.methods) {
            if (!method.name.equals("<init>")) continue;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof FieldInsnNode)) continue;
                FieldInsnNode field = (FieldInsnNode) instruction;
                if (field.getOpcode() != PUTFIELD || !field.name.equals("fontDisplayLists")) continue;
                AbstractInsnNode allocation = field.getPrevious();
                if (!(allocation instanceof MethodInsnNode) || !((MethodInsnNode) allocation).owner.equals("avd"))
                    throw new IllegalStateException("Font allocation changed");
                InsnList registration = new InsnList();
                registration.add(new InsnNode(POP)); // original list count
                registration.add(new VarInsnNode(ALOAD, 0));
                registration.add(new FieldInsnNode(GETFIELD, cls.name, legacy ? "d" : "fixedWidth", legacy ? "[I" : "I"));
                registration.add(new MethodInsnNode(INVOKESTATIC, "Svg7Graphics", legacy ? "legacy" : "editor", legacy ? "([ILjava/lang/Object;)I" : "(ILjava/lang/Object;)I", false));
                registration.insertBefore(registration.getLast(), new VarInsnNode(ALOAD, legacy ? 2 : 1));
                method.instructions.insertBefore(allocation, registration);
                method.instructions.remove(allocation);
                while (field.getNext() != null) method.instructions.remove(field.getNext());
                method.instructions.add(new InsnNode(RETURN));
                method.localVariables = null;
                replaced = true;
                break;
            }
        }
        if (!replaced) throw new IllegalStateException("Font constructor not found");
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cls.accept(writer); return writer.toByteArray();
    }

    private static byte[] patchGl(byte[] bytes) {
        ClassNode cls = new ClassNode(); new ClassReader(bytes).accept(cls, 0);
        Map<String, String> font = new HashMap<>();
        font.put("glCallLists", "draw"); font.put("glNewList", "begin");
        font.put("glEndList", "end"); font.put("glColor3f", "color3f");
        Set<String> drawing = new HashSet<>(Arrays.asList("glTranslatef", "glScalef", "glRotatef",
            "glPushMatrix", "glPopMatrix", "glColor4f", "glLineWidth", "glLogicOp",
            "glEnableColorLogic", "glDisableColorLogic", "glPushAttrib", "glPopAttrib"));
        for (MethodNode method : cls.methods) {
            if (!method.name.startsWith("gl")) continue;
            clear(method);
            if (font.containsKey(method.name) || drawing.contains(method.name)) {
                int slot = 0;
                for (Type type : Type.getArgumentTypes(method.desc)) {
                    method.instructions.add(new VarInsnNode(type.getOpcode(ILOAD), slot));
                    slot += type.getSize();
                }
                boolean fontCommand = font.containsKey(method.name);
                method.instructions.add(new MethodInsnNode(INVOKESTATIC, fontCommand ? "Svg7Graphics" : "Svg7Draw",
                    fontCommand ? font.get(method.name) : method.name, method.desc, false));
            } else if (method.desc.endsWith(")I")) method.instructions.add(new InsnNode(ICONST_0));
            else if (method.desc.endsWith(")F")) method.instructions.add(new InsnNode(FCONST_0));
            method.instructions.add(new InsnNode(Type.getReturnType(method.desc).getOpcode(IRETURN)));
        }
        return write(cls);
    }

    private static void clear(MethodNode method) {
        method.instructions.clear(); method.tryCatchBlocks.clear(); method.localVariables = null;
    }

    private static byte[] write(ClassNode cls) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cls.accept(writer); return writer.toByteArray();
    }

    private static byte[] migrateDrawing(byte[] bytes) {
        ClassNode cls = new ClassNode(); new ClassReader(bytes).accept(cls, 0);
        for (MethodNode method : cls.methods) {
            if (cls.name.equals("com/litemod/MacroBridge") && method.name.equals("resetRenderState")) {
                clear(method);
                method.instructions.add(new InsnNode(RETURN));
            }
            if (cls.name.equals("com/mumfrey/liteloader/gl/GLClippingPlanes") && method.name.startsWith("gl")) {
                clear(method);
                int count = Type.getArgumentTypes(method.desc).length;
                for (int i = 0; i < count; i++) method.instructions.add(new VarInsnNode(ILOAD, i));
                method.instructions.add(new MethodInsnNode(INVOKESTATIC, "Svg7Draw", method.name, method.desc, false));
                method.instructions.add(new InsnNode(RETURN));
            }
            if (cls.name.endsWith("/AbstractionLayer") && method.name.equals("bindTexture") && method.desc.equals("(Ljy;)V")) {
                // Preserve texture registration and also supply the resource to SDK mesh draws.
                method.instructions.insert(new MethodInsnNode(INVOKESTATIC, "Svg7Draw", "bind", "(Ljava/lang/Object;)V", false));
                method.instructions.insert(new VarInsnNode(ALOAD, 0));
            }
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof FieldInsnNode) {
                    FieldInsnNode field = (FieldInsnNode) instruction;
                    // The old shader toggle has no equivalent in the Vulkan backend.
                    if (field.getOpcode() == GETSTATIC && field.owner.equals("bqs") && field.name.equals("O"))
                        method.instructions.set(field, new InsnNode(ICONST_0));
                }
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.owner.equals("dev/xavier/stein/loader/compat/Reflect") && call.name.equals("setField")) {
                    call.owner = "Svg7Reflect";
                } else if (call.owner.equals("net/eq2online/macros/gui/controls/GuiTextEditor")
                        && call.name.equals("a") && call.desc.equals("(IIIII)V") && call.getOpcode() == INVOKESTATIC) {
                    call.owner = "Svg7Draw"; call.name = "rect";
                } else if (call.owner.equals("avd") && (call.name.equals("c") || call.name.equals("f"))) {
                    call.owner = "Svg7Draw"; call.name = call.name.equals("c") ? "bytes" : "ints";
                } else if (call.owner.equals("org/lwjgl/opengl/GL11") && call.name.equals("glTexSubImage2D")) {
                    call.owner = "Svg7Draw"; call.name = "uploadSkin";
                }
            }
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cls.accept(new ClassRemapper(writer, new Remapper(ASM9) {
            @Override public String map(String name) {
                switch (name) {
                    case "bfx": return "Svg7Draw";
                    case "bfd": return "Svg7Draw$Vertices";
                    case "bmu": case "bms": return "Svg7Draw$Format";
                    default: return name;
                }
            }
        }));
        return writer.toByteArray();
    }
}
