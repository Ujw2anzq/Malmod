package de.malmod;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

public class PaintScreen extends Screen {
    private static final int[] PALETTE = {
            0xFF000000, 0xFF555555, 0xFFAAAAAA, 0xFFFFFFFF,
            0xFFB02E26, 0xFFF9801D, 0xFFFED83D, 0xFF80C71F,
            0xFF5E7C16, 0xFF3C8D2F, 0xFF169C9C, 0xFF3AB3DA,
            0xFF3C44AA, 0xFF8932B8, 0xFFC74EBD, 0xFFF38BAA,
            0xFF835432, 0xFF5C3A1E, 0xFFB8945F, 0xFFE8C39E,
            0xFF7FB238, 0xFF4040FF, 0xFFFF0000, 0x00000000};
    private static final int LIST_W = 130, ROW = 11, TOP = 34;

    private static String search = "stone";
    private static Identifier current;
    private static int color = 0xFFB02E26;

    private final List<Identifier> all = new ArrayList<>();
    private List<Identifier> shown = List.of();
    private final ArrayDeque<int[]> undo = new ArrayDeque<>();
    private BufferedImage image;
    private EditBox hex;
    private int scroll;
    private boolean fillMode, unsaved, changed;

    public PaintScreen() {
        super(Component.literal("Malmod"));
        Minecraft.getInstance().getResourceManager()
                .listResources("textures", id -> id.getPath().endsWith(".png"))
                .keySet().stream()
                .filter(id -> !id.getPath().startsWith("textures/colormap/"))
                .filter(id -> Files.exists(GrayPack.file(id)))
                .sorted((a, b) -> a.toString().compareTo(b.toString()))
                .forEach(all::add);
    }

    @Override
    protected void init() {
        EditBox box = new EditBox(font, 5, 14, LIST_W - 10, 16, Component.literal("Suche"));
        box.setValue(search);
        box.setResponder(this::filter);
        addRenderableWidget(box);
        filter(search);

        int x = width - 68;
        hex = new EditBox(font, x, 122, 62, 16, Component.literal("Hex"));
        hex.setMaxLength(6);
        hex.setValue(String.format("%06X", color & 0xFFFFFF));
        hex.setResponder(s -> {
            if (s.matches("[0-9a-fA-F]{6}")) color = 0xFF000000 | Integer.parseInt(s, 16);
        });
        addRenderableWidget(hex);
        addRenderableWidget(Button.builder(Component.literal(fillMode ? "Füllen" : "Stift"), b -> {
            fillMode = !fillMode;
            b.setMessage(Component.literal(fillMode ? "Füllen" : "Stift"));
        }).bounds(x, 142, 62, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Zurück"), b -> undo()).bounds(x, 162, 62, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Fertig"), b -> onClose()).bounds(x, 182, 62, 18).build());
        if (current != null && image == null) open(current);
    }

    private void filter(String text) {
        search = text;
        scroll = 0;
        shown = all.stream().filter(id -> id.toString().contains(text.toLowerCase())).toList();
    }

    private void open(Identifier id) {
        save();
        try {
            image = ImageIO.read(GrayPack.file(id).toFile());
            current = id;
            undo.clear();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void save() {
        if (!unsaved || image == null) return;
        try {
            GrayPack.save(image, GrayPack.file(current));
            unsaved = false;
            changed = true;
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private int[] pixels() {
        return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
    }

    private void undo() {
        if (image == null || undo.isEmpty()) return;
        image.setRGB(0, 0, image.getWidth(), image.getHeight(), undo.pop(), 0, image.getWidth());
        unsaved = true;
    }

    private void remember() {
        undo.push(pixels());
        if (undo.size() > 30) undo.removeLast();
    }

    private double scale() {
        return Math.min((width - LIST_W - 80.0) / image.getWidth(), (height - TOP - 10.0) / image.getHeight());
    }

    private boolean paint(double mx, double my, boolean pick) {
        if (image == null) return false;
        double s = scale();
        int x = (int) Math.floor((mx - LIST_W) / s), y = (int) Math.floor((my - TOP) / s);
        if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight()) return false;
        if (pick) {
            color = image.getRGB(x, y);
            hex.setValue(String.format("%06X", color & 0xFFFFFF));
        } else if (fillMode) {
            fill(x, y);
        } else {
            image.setRGB(x, y, color);
            unsaved = true;
        }
        return true;
    }

    private void fill(int startX, int startY) {
        int old = image.getRGB(startX, startY);
        if (old == color) return;
        ArrayDeque<int[]> todo = new ArrayDeque<>();
        todo.add(new int[]{startX, startY});
        while (!todo.isEmpty()) {
            int[] p = todo.pop();
            if (p[0] < 0 || p[1] < 0 || p[0] >= image.getWidth() || p[1] >= image.getHeight()) continue;
            if (image.getRGB(p[0], p[1]) != old) continue;
            image.setRGB(p[0], p[1], color);
            todo.push(new int[]{p[0] + 1, p[1]});
            todo.push(new int[]{p[0] - 1, p[1]});
            todo.push(new int[]{p[0], p[1] + 1});
            todo.push(new int[]{p[0], p[1] - 1});
        }
        unsaved = true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (mx < LIST_W && my >= TOP) {
            int index = scroll + (int) (my - TOP) / ROW;
            if (index < shown.size()) open(shown.get(index));
            return true;
        }
        for (int i = 0; i < PALETTE.length; i++) {
            int x = width - 68 + (i % 4) * 16, y = 20 + (i / 4) * 16;
            if (mx >= x && mx < x + 14 && my >= y && my < y + 14) {
                color = PALETTE[i];
                hex.setValue(String.format("%06X", color & 0xFFFFFF));
                color = PALETTE[i]; // behält Transparenz
                return true;
            }
        }
        boolean pick = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
        if (image != null && mx >= LIST_W && mx < width - 72 && my >= TOP) {
            if (!pick) remember();
            if (paint(mx, my, pick)) return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!fillMode && event.button() == InputConstants.MOUSE_BUTTON_LEFT
                && event.x() < width - 72 && paint(event.x(), event.y(), false)) return true;
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Math.max(0, Math.min(shown.size() - 1, scroll - (int) Math.signum(sy) * 3));
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, width, height, 0xE0101010);
        super.extractRenderState(g);
        g.text(font, "Textur suchen", 5, 4, 0xFFFFFFFF);
        for (int i = scroll, y = TOP; i < shown.size() && y + ROW <= height; i++, y += ROW) {
            Identifier id = shown.get(i);
            String name = id.getPath().substring("textures/".length()).replace(".png", "");
            name = name.substring(name.lastIndexOf('/') + 1);
            g.text(font, font.plainSubstrByWidth(name, LIST_W - 8), 5, y,
                    id.equals(current) ? 0xFFFFFF55 : 0xFFCCCCCC);
        }
        for (int i = 0; i < PALETTE.length; i++) {
            int x = width - 68 + (i % 4) * 16, y = 20 + (i / 4) * 16;
            g.fill(x, y, x + 14, y + 14, PALETTE[i] == 0 ? 0xFF303030 : PALETTE[i]);
        }
        g.fill(width - 68, 6, width - 6, 17, color);
        if (image == null) {
            g.text(font, "Links eine Textur anklicken", LIST_W + 5, TOP, 0xFFFFFFFF);
            return;
        }
        g.text(font, current.getPath(), LIST_W, 20, 0xFFFFFFFF);
        double s = scale();
        int w = image.getWidth(), h = image.getHeight();
        g.fill(LIST_W, TOP, LIST_W + (int) (w * s), TOP + (int) (h * s), 0xFF303030);
        for (int y = 0; y < h; y++) {
            for (int x = 0, end; x < w; x = end) { // gleiche Farben zusammenfassen
                int c = image.getRGB(x, y);
                for (end = x + 1; end < w && image.getRGB(end, y) == c; end++) ;
                if ((c >>> 24) != 0) {
                    g.fill(LIST_W + (int) (x * s), TOP + (int) (y * s),
                            LIST_W + (int) (end * s), TOP + (int) ((y + 1) * s), c);
                }
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public void onClose() {
        save();
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(null);
        if (changed) mc.reloadResourcePacks();
    }
}
