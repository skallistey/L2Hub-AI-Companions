import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Build-time, single-method bytecode patcher for the pinned CT 2.6 High Five
 * AutoUse loop. It adds one pre-cast policy gate and leaves the native cast
 * implementation and the method's binary signature unchanged.
 */
public final class HighFiveAutoUseBytecodePatcher
{
    private static final String TARGET_CLASS = "org/l2jmobius/gameserver/taskmanagers/AutoUseTaskManager$AutoUse.class";
    private static final String METHOD_NAME = "canUseMagic";
    private static final String METHOD_DESC =
        "(Lorg/l2jmobius/gameserver/entity/actor/Playable;"
        + "Lorg/l2jmobius/gameserver/entity/WorldObject;"
        + "Lorg/l2jmobius/gameserver/mechanics/skill/Skill;)Z";
    private static final String HOOK_OWNER = "org/l2jmobius/gameserver/managers/phantom/HighFiveAutoUseHook";
    private static final String HOOK_DESC =
        "(Lorg/l2jmobius/gameserver/entity/actor/Playable;"
        + "Lorg/l2jmobius/gameserver/entity/WorldObject;"
        + "Lorg/l2jmobius/gameserver/mechanics/skill/Skill;)Z";

    private HighFiveAutoUseBytecodePatcher()
    {
    }

    public static void main(String[] args) throws Exception
    {
        if (args.length != 2)
        {
            throw new IllegalArgumentException("Usage: HighFiveAutoUseBytecodePatcher <input.jar> <output.jar>");
        }
        patchJar(Path.of(args[0]), Path.of(args[1]));
    }

    private static void patchJar(Path input, Path output) throws IOException
    {
        boolean patched = false;
        try (ZipFile source = new ZipFile(input.toFile());
            OutputStream fileOut = Files.newOutputStream(output);
            ZipOutputStream target = new ZipOutputStream(fileOut))
        {
            final Enumeration<? extends ZipEntry> entries = source.entries();
            while (entries.hasMoreElements())
            {
                final ZipEntry entry = entries.nextElement();
                final String name = entry.getName();
                if (isSignatureFile(name))
                {
                    continue;
                }

                final ZipEntry copy = new ZipEntry(name);
                if (entry.getTime() >= 0)
                {
                    copy.setTime(entry.getTime());
                }
                target.putNextEntry(copy);
                try (InputStream stream = source.getInputStream(entry))
                {
                    final byte[] bytes = stream.readAllBytes();
                    if (TARGET_CLASS.equals(name))
                    {
                        target.write(patchClass(bytes));
                        patched = true;
                    }
                    else
                    {
                        target.write(bytes);
                    }
                }
                target.closeEntry();
            }
        }
        if (!patched)
        {
            Files.deleteIfExists(output);
            throw new IllegalStateException("Pinned AutoUse inner class was not found: " + TARGET_CLASS);
        }
        System.out.println("Injected HighFiveAutoUseHook into " + TARGET_CLASS);
    }

    private static boolean isSignatureFile(String name)
    {
        final String upper = name.toUpperCase(java.util.Locale.ROOT);
        return upper.startsWith("META-INF/")
            && (upper.endsWith(".SF") || upper.endsWith(".RSA") || upper.endsWith(".DSA")
                || upper.endsWith(".EC") || upper.matches("META-INF/SIG-[^/]+"));
    }

    private static byte[] patchClass(byte[] original)
    {
        final String constants = new String(original, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (constants.contains("HighFiveAutoUseHook"))
        {
            throw new IllegalStateException("AutoUse hook is already present; refusing to patch twice.");
        }

        final ClassReader reader = new ClassReader(original);
        final ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        final int[] matches = { 0 };
        final ClassVisitor visitor = new ClassVisitor(Opcodes.ASM9, writer)
        {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                String signature, String[] exceptions)
            {
                final MethodVisitor downstream = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!METHOD_NAME.equals(name) || !METHOD_DESC.equals(descriptor))
                {
                    return downstream;
                }
                matches[0]++;
                return new MethodVisitor(Opcodes.ASM9, downstream)
                {
                    @Override
                    public void visitCode()
                    {
                        super.visitCode();
                        final Label continueNativeChecks = new Label();
                        visitVarInsn(Opcodes.ALOAD, 1);
                        visitVarInsn(Opcodes.ALOAD, 2);
                        visitVarInsn(Opcodes.ALOAD, 3);
                        visitMethodInsn(Opcodes.INVOKESTATIC, HOOK_OWNER, "allow", HOOK_DESC, false);
                        visitJumpInsn(Opcodes.IFNE, continueNativeChecks);
                        visitInsn(Opcodes.ICONST_0);
                        visitInsn(Opcodes.IRETURN);
                        visitLabel(continueNativeChecks);
                    }
                };
            }
        };
        reader.accept(visitor, 0);
        if (matches[0] != 1)
        {
            throw new IllegalStateException("Expected exactly one native AutoUse canUseMagic method, found " + matches[0]);
        }
        return writer.toByteArray();
    }
}
