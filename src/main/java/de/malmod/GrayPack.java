package de.malmod;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.resources.Resource;

import javax.imageio.ImageIO;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Erzeugt ein Ressourcenpaket mit farblosen Kopien aller Texturen. */
public class GrayPack {
    public static final Path ROOT = FabricLoader.getInstance().getGameDir().resolve("resourcepacks/malmod");
    public static volatile boolean ready;

    public static Path file(Identifier id) {
        return ROOT.resolve("assets").resolve(id.getNamespace()).resolve(id.getPath());
    }

    public static void setup(Minecraft mc) {
        if (Files.exists(ROOT.resolve("fertig.txt"))) {
            enable(mc);
            return;
        }
        Map<Identifier, Resource> textures = mc.getResourceManager()
                .listResources("textures", id -> id.getPath().endsWith(".png"));
        Thread worker = new Thread(() -> {
            try {
                for (var entry : textures.entrySet()) convert(mc, entry.getKey(), entry.getValue());
                writeMeta();
                Files.writeString(ROOT.resolve("fertig.txt"), "ok");
                mc.execute(() -> enable(mc));
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, "malmod-grau");
        worker.setDaemon(true);
        worker.start();
    }

    private static void convert(Minecraft mc, Identifier id, Resource resource) {
        Path target = file(id);
        if (Files.exists(target)) return; // Bemaltes nie überschreiben
        try (InputStream in = resource.open()) {
            BufferedImage src = ImageIO.read(in);
            if (src == null) return;
            int w = src.getWidth(), h = src.getHeight();
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            // Colormaps färben Gras und Laub ein: weiß = keine Färbung
            boolean colormap = id.getPath().startsWith("textures/colormap/");
            boolean gray = src.getColorModel().getColorSpace().getType() == ColorSpace.TYPE_GRAY;
            var raster = src.getRaster();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int argb = src.getRGB(x, y);
                    int l;
                    if (colormap) {
                        l = 255;
                    } else if (gray) { // getRGB würde Graubilder aufhellen
                        int max = (1 << src.getSampleModel().getSampleSize(0)) - 1;
                        l = raster.getSample(x, y, 0) * 255 / max;
                    } else {
                        l = (((argb >> 16) & 255) * 30 + ((argb >> 8) & 255) * 59 + (argb & 255) * 11) / 100;
                    }
                    out.setRGB(x, y, (argb & 0xFF000000) | (l << 16) | (l << 8) | l);
                }
            }
            save(out, target);
            // Animationsdaten mitkopieren, sonst gehen Animationen kaputt
            Identifier metaId = Identifier.fromNamespaceAndPath(id.getNamespace(), id.getPath() + ".mcmeta");
            var meta = mc.getResourceManager().getResource(metaId);
            if (meta.isPresent()) {
                try (InputStream m = meta.get().open()) {
                    Files.write(file(metaId), m.readAllBytes());
                }
            }
        } catch (IOException e) {
            System.err.println("[Malmod] " + id + ": " + e.getMessage());
        }
    }

    public static void save(BufferedImage image, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        ImageIO.write(image, "png", target.toFile());
    }

    private static void writeMeta() throws IOException {
        var format = SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES);
        String version = "[" + format.major() + "," + format.minor() + "]";
        Files.createDirectories(ROOT);
        Files.writeString(ROOT.resolve("pack.mcmeta"), "{\"pack\":{\"description\":\"Malmod\",\"min_format\":"
                + version + ",\"max_format\":" + version + "}}");
    }

    private static void enable(Minecraft mc) {
        PackRepository repo = mc.getResourcePackRepository();
        repo.reload();
        if (!repo.getSelectedIds().contains("file/malmod") && repo.addPack("file/malmod")) {
            mc.options.updateResourcePacks(repo);
        }
        ready = true;
    }
}
