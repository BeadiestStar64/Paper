import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

// spark embeds ASM under a private package. Use Paper's ASM dependency for its class inspection.
class RewriteSparkAsm {
    private static final String SPARK_ASM = "me/lucko/spark/paper/lib/asm/";
    private static final String ASM = "org/objectweb/asm/";
    private static final LocalDateTime ZIP_TIMESTAMP = LocalDateTime.of(1980, 2, 1, 0, 0);

    private static final Remapper ASM_PACKAGE = new Remapper(org.objectweb.asm.Opcodes.ASM9) {
        @Override
        public String map(String name) {
            return name.startsWith(SPARK_ASM) ? ASM + name.substring(SPARK_ASM.length()) : name;
        }
    };

    public static void main(String[] args) throws IOException {
        Path source = Path.of(args[0]);
        Path target = Path.of(args[1]).toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), "spark-paper-", ".jar");
        try {
            rewrite(source, temporary);
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void rewrite(Path source, Path target) throws IOException {
        try (var input = new ZipFile(source.toFile()); var output = new ZipOutputStream(Files.newOutputStream(target))) {
            var entries = input.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || name.startsWith(SPARK_ASM) || name.contains("/" + SPARK_ASM)
                    || name.equals("META-INF/MANIFEST.MF") || name.equals("module-info.class") || name.endsWith("/module-info.class")) {
                    continue;
                }

                ZipEntry rewritten = new ZipEntry(name);
                rewritten.setTimeLocal(ZIP_TIMESTAMP);
                output.putNextEntry(rewritten);
                try (var data = input.getInputStream(entry)) {
                    if (name.endsWith(".class")) {
                        output.write(remapClass(data.readAllBytes()));
                    } else {
                        data.transferTo(output);
                    }
                }
                output.closeEntry();
            }
        }
    }

    private static byte[] remapClass(byte[] original) {
        if (!new String(original, StandardCharsets.ISO_8859_1).contains(SPARK_ASM)) {
            return original;
        }
        var writer = new ClassWriter(0);
        new ClassReader(original).accept(new ClassRemapper(writer, ASM_PACKAGE), 0);
        return writer.toByteArray();
    }
}
