package com.darkclient;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.entity.BeaconBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BrewingStandBlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.DispenserBlockEntity;
import net.minecraft.block.entity.DropperBlockEntity;
import net.minecraft.block.entity.EnderChestBlockEntity;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.block.entity.HopperBlockEntity;
import net.minecraft.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderPhase;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.entity.vehicle.AbstractBoatEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import org.lwjgl.glfw.GLFW;

public class DarkClient implements ClientModInitializer {
    public static final String NAME = "DarkClient";
    private static KeyBinding guiKey;
    private static KeyBinding altGuiKey;
    private static boolean openGui;
    private static boolean wasInWorld;
    private static String searchFilter = "";
    private static int globalTick;
    private static final boolean[] prevKeyDown = new boolean[GLFW.GLFW_KEY_LAST + 1];

    public static int countEntities(World world) {
        if (!(world instanceof ClientWorld cw)) return 0;
        int count = 0;
        for (Entity ignored : cw.getEntities()) {
            count++;
        }
        return count;
    }

    @Override
    public void onInitializeClient() {
        try {
            Modules.init();
            ConfigManager.load();

            guiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                    "key.darkclient.gui",
                    InputUtil.Type.KEYSYM,
                    GLFW.GLFW_KEY_RIGHT_SHIFT,
                    "category.darkclient"
            ));
            altGuiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                    "key.darkclient.gui_alt",
                    InputUtil.Type.KEYSYM,
                    GLFW.GLFW_KEY_G,
                    "category.darkclient"
            ));

            ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                    dispatcher.register(ClientCommandManager.literal("dc").executes(ctx -> {
                        openGui = true;
                        return 1;
                    }))
            );

            ClientTickEvents.END_CLIENT_TICK.register(mc -> {
                if (mc == null) return;
                try {
                    globalTick++;
                    handleModuleKeybinds(mc);

                    boolean pressed = false;
                    while (guiKey != null && guiKey.wasPressed()) {
                        pressed = true;
                    }
                    while (altGuiKey != null && altGuiKey.wasPressed()) {
                        pressed = true;
                    }
                    if ((pressed || openGui) && mc.currentScreen == null && mc.player != null) {
                        openGui = false;
                        mc.setScreen(new ClickGui());
                    }

                    boolean inWorld = mc.player != null && mc.world != null;
                    if (!inWorld && wasInWorld) {
                        Modules.onWorldLeave();
                        ConfigManager.save();
                    }
                    wasInWorld = inWorld;

                    if (inWorld) {
                        Modules.tick();
                    }
                } catch (Throwable ignored) {
                }
            });

            WorldRenderEvents.LAST.register(Render::onWorldRender);
            HudRenderCallback.EVENT.register(Hud::render);
        } catch (Throwable ignored) {
        }
    }

    private static void handleModuleKeybinds(MinecraftClient mc) {
        if (mc.getWindow() == null || mc.currentScreen != null) return;
        long handle = mc.getWindow().getHandle();
        for (int k = GLFW.GLFW_KEY_SPACE; k <= GLFW.GLFW_KEY_LAST; k++) {
            boolean down = false;
            try {
                down = GLFW.glfwGetKey(handle, k) == GLFW.GLFW_PRESS;
            } catch (Throwable ignored) {
            }
            boolean justPressed = down && !prevKeyDown[k];
            prevKeyDown[k] = down;

            if (justPressed) {
                for (Module m : Modules.list) {
                    if (m.keybind == k) {
                        m.toggle();
                        ConfigManager.save();
                    }
                }
            }
        }
    }

    public static String keyName(int keyCode) {
        if (keyCode <= GLFW.GLFW_KEY_UNKNOWN) return "None";
        String name = GLFW.glfwGetKeyName(keyCode, 0);
        if (name != null && !name.isBlank()) {
            return name.toUpperCase();
        }
        return switch (keyCode) {
            case GLFW.GLFW_KEY_SPACE -> "SPACE";
            case GLFW.GLFW_KEY_LEFT_SHIFT -> "L-SHIFT";
            case GLFW.GLFW_KEY_RIGHT_SHIFT -> "R-SHIFT";
            case GLFW.GLFW_KEY_LEFT_CONTROL -> "L-CTRL";
            case GLFW.GLFW_KEY_LEFT_ALT -> "L-ALT";
            case GLFW.GLFW_KEY_TAB -> "TAB";
            case GLFW.GLFW_KEY_ENTER -> "ENTER";
            default -> "KEY_" + keyCode;
        };
    }

    public static abstract class Setting {
        public final String name;

        protected Setting(String name) {
            this.name = name;
        }

        public abstract String valueLabel();

        public abstract void cycle(boolean forward);

        public abstract void resetDefault();

        public abstract String serialize();

        public abstract void deserialize(String raw);
    }

    public static class BoolSetting extends Setting {
        public boolean value;
        public final boolean defaultValue;

        public BoolSetting(String name, boolean defaultValue) {
            super(name);
            this.value = defaultValue;
            this.defaultValue = defaultValue;
        }

        @Override
        public String valueLabel() {
            return value ? "ON" : "OFF";
        }

        @Override
        public void cycle(boolean forward) {
            this.value = !this.value;
        }

        @Override
        public void resetDefault() {
            this.value = this.defaultValue;
        }

        @Override
        public String serialize() {
            return Boolean.toString(value);
        }

        @Override
        public void deserialize(String raw) {
            this.value = Boolean.parseBoolean(raw.trim());
        }
    }

    public static class IntSetting extends Setting {
        public int value;
        public final int defaultValue;
        public final int min;
        public final int max;
        public final int step;

        public IntSetting(String name, int defaultValue, int min, int max, int step) {
            super(name);
            this.value = defaultValue;
            this.defaultValue = defaultValue;
            this.min = min;
            this.max = max;
            this.step = Math.max(1, step);
        }

        @Override
        public String valueLabel() {
            return Integer.toString(value);
        }

        public void setFromRatio(double ratio) {
            double clamped = Math.max(0.0, Math.min(1.0, ratio));
            int raw = (int) Math.round(this.min + clamped * (this.max - this.min));
            int snapped = this.min + (int) Math.round((double) (raw - this.min) / this.step) * this.step;
            this.value = Math.max(this.min, Math.min(this.max, snapped));
        }

        public double ratio() {
            if (this.max <= this.min) return 0.0;
            return (double) (this.value - this.min) / (double) (this.max - this.min);
        }

        @Override
        public void cycle(boolean forward) {
            int next = forward ? this.value + this.step : this.value - this.step;
            if (next > this.max) {
                this.value = this.min;
            } else if (next < this.min) {
                this.value = this.max;
            } else {
                this.value = next;
            }
        }

        @Override
        public void resetDefault() {
            this.value = this.defaultValue;
        }

        @Override
        public String serialize() {
            return Integer.toString(value);
        }

        @Override
        public void deserialize(String raw) {
            try {
                int parsed = Integer.parseInt(raw.trim());
                this.value = Math.max(this.min, Math.min(this.max, parsed));
            } catch (NumberFormatException ignored) {
            }
        }
    }

    public static class ConfigManager {
        private static final Path CONFIG_PATH = FabricLoader.getInstance()
                .getConfigDir()
                .resolve("darkclient-config.properties");

        public static void load() {
            try {
                if (!Files.exists(CONFIG_PATH)) return;
                List<String> lines = Files.readAllLines(CONFIG_PATH, StandardCharsets.UTF_8);
                for (String line : lines) {
                    if (line == null || !line.contains("=")) continue;
                    String[] parts = line.split("=", 2);
                    String key = parts[0].trim();
                    String val = parts[1].trim();

                    if (key.startsWith("mod.")) {
                        String modName = key.substring(4);
                        boolean enabled = Boolean.parseBoolean(val);
                        for (Module m : Modules.list) {
                            if (m.name.equalsIgnoreCase(modName) || m.codeName.equalsIgnoreCase(modName)) {
                                m.enabled = enabled;
                            }
                        }
                    } else if (key.startsWith("bind.")) {
                        String modName = key.substring(5);
                        int bind = Integer.parseInt(val);
                        for (Module m : Modules.list) {
                            if (m.name.equalsIgnoreCase(modName) || m.codeName.equalsIgnoreCase(modName)) {
                                m.keybind = bind;
                            }
                        }
                    } else if (key.startsWith("set.")) {
                        String rest = key.substring(4);
                        int dot = rest.indexOf('.');
                        if (dot <= 0) continue;
                        String modName = rest.substring(0, dot);
                        String settingName = rest.substring(dot + 1);
                        for (Module m : Modules.list) {
                            if (m.name.equalsIgnoreCase(modName) || m.codeName.equalsIgnoreCase(modName)) {
                                for (Setting s : m.settings) {
                                    if (s.name.equalsIgnoreCase(settingName)) {
                                        s.deserialize(val);
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (IOException ignored) {
            }
        }

        public static void save() {
            try {
                Files.createDirectories(CONFIG_PATH.getParent());
                List<String> lines = new ArrayList<>();
                lines.add("# DarkClient Configuration, Keybinds & Module Settings");
                for (Module m : Modules.list) {
                    lines.add("mod." + m.codeName + "=" + m.enabled);
                    lines.add("bind." + m.codeName + "=" + m.keybind);
                    for (Setting s : m.settings) {
                        lines.add("set." + m.codeName + "." + s.name + "=" + s.serialize());
                    }
                }
                Files.write(CONFIG_PATH, lines, StandardCharsets.UTF_8);
            } catch (IOException ignored) {
            }
        }
    }

    public enum Category {
        COMBAT("COMBAT"),
        MISC("MISC"),
        DONUT("DONUT"),
        BASEFINDING("BASEFINDING"),
        RENDER("RENDER"),
        CLIENT("CLIENT");

        public final String title;

        Category(String title) {
            this.title = title;
        }
    }

    public static class Modules {
        public static final List<Module> list = new ArrayList<>();

        public static void init() {
            list.clear();

            // COMBAT
            list.add(new AutoTotem());
            list.add(new TriggerBot());
            list.add(new AutoArmor());
            list.add(new AutoClicker());
            list.add(new AimAssist());
            list.add(new CritJump());
            list.add(new ShieldGuard());
            list.add(new AutoBow());

            // MISC
            list.add(new AutoWalk());
            list.add(new AutoMine());
            list.add(new Sprint());
            list.add(new ElytraGlide());
            list.add(new Step());
            list.add(new SafeWalk());
            list.add(new AutoJump());
            list.add(new NoSlowdown());
            list.add(new AirJump());
            list.add(new FastFall());
            list.add(new BoatFly());
            list.add(new FastPlace());

            // DONUT
            list.add(new AutoEat());
            list.add(new AutoLog());
            list.add(new AntiTrap());
            list.add(new AntiAfk());
            list.add(new AutoRespawn());
            list.add(new PanicDisconnect());

            // BASEFINDING
            list.add(new StorageEsp());
            list.add(new OreEsp());
            list.add(new BrokenEsp());

            // RENDER
            list.add(new PlayerEsp());
            list.add(new MobEsp());
            list.add(new Tracers());
            list.add(new Fullbright());
            list.add(new FreeLook());
            list.add(new FreeCam());

            // CLIENT
            list.add(new NameProtect());
        }

        public static void tick() {
            for (Module m : list) {
                if (!m.enabled) continue;
                try {
                    m.onTick();
                } catch (Throwable ignored) {
                }
            }
        }

        public static void onWorldLeave() {
            for (Module m : list) {
                if (!m.enabled) continue;
                try {
                    m.onDisable();
                } catch (Throwable ignored) {
                }
            }
        }

        public static List<Module> byCategory(Category cat) {
            List<Module> out = new ArrayList<>();
            String q = searchFilter == null ? "" : searchFilter.trim().toLowerCase();
            for (Module m : list) {
                if (m.category != cat) continue;
                if (!q.isEmpty()
                        && !m.name.toLowerCase().contains(q)
                        && !m.codeName.toLowerCase().contains(q)
                        && !m.description.toLowerCase().contains(q)) {
                    continue;
                }
                out.add(m);
            }
            return out;
        }

        @SuppressWarnings("unchecked")
        public static <T extends Module> T get(Class<T> c) {
            for (Module m : list) {
                if (!c.isInstance(m)) continue;
                return (T) m;
            }
            return null;
        }
    }

    public static class ClickGui extends Screen {
        private static final int PANEL_W = 116;
        private static final int HEADER_H = 14;
        private static final int ROW_H = 14;
        private static final int SUB_H = 20;
        private static final int BIND_H = 14;
        private static final int GAP = 6;

        private final Map<Category, int[]> panelPos = new LinkedHashMap<>();
        private Category draggingCat;
        private double dragOffsetX;
        private double dragOffsetY;
        private Module listeningBindModule;
        private IntSetting draggingSlider;
        private boolean searchFocused;
        private String hoveredDesc;
        private int resetBtnX;
        private int resetBtnY;
        private int resetBtnW = 76;
        private int resetBtnH = 14;

        public ClickGui() {
            super(Text.literal(DarkClient.NAME));
            int idx = 0;
            for (Category c : Category.values()) {
                panelPos.put(c, new int[]{idx * (PANEL_W + GAP), 0});
                idx++;
            }
        }

        private void layoutPanelsIfNeeded() {
            int count = Category.values().length;
            int totalW = count * PANEL_W + (count - 1) * GAP;
            int startX = Math.max(4, (this.width - totalW) / 2);
            int startY = Math.max(18, (this.height / 2) - 96);
            int idx = 0;
            for (Category c : Category.values()) {
                int[] p = panelPos.get(c);
                if (p != null && p[1] == 0) {
                    p[0] = startX + idx * (PANEL_W + GAP);
                    p[1] = startY;
                }
                idx++;
            }

            this.resetBtnW = 76;
            this.resetBtnH = 14;
            this.resetBtnX = Math.max(4, (this.width - this.resetBtnW) / 2);
            this.resetBtnY = this.height - 20;
        }

        private int computePanelBodyHeight(List<Module> mods) {
            if (mods.isEmpty()) return ROW_H + 2;
            int h = 2;
            for (Module m : mods) {
                h += ROW_H;
                if (m.expanded && !m.settings.isEmpty()) {
                    h += m.settings.size() * SUB_H + BIND_H;
                }
            }
            return h;
        }

        private int[] inlineSliderBounds(int px, int ry) {
            int tx = px + 6;
            int ty = ry + 13;
            int tw = PANEL_W - 12;
            int th = 4;
            return new int[]{tx, ty, tw, th};
        }

        @Override
        public void render(DrawContext g, int mx, int my, float delta) {
            try {
                layoutPanelsIfNeeded();
                g.fill(0, 0, this.width, this.height, 0x66000000);
                this.hoveredDesc = null;

                g.fill(4, 3, 218, 15, Theme.PANEL_BG);
                g.drawBorder(4, 3, 214, 12, Theme.BORDER);
                g.drawText(this.textRenderer, DarkClient.NAME + " | LMB: Toggle | Arrow: Settings", 8, 6, Theme.TEXT_BRIGHT, false);

                int sbW = 136;
                int sbH = 13;
                int sbX = this.width - sbW - 4;
                int sbY = 3;
                g.fill(sbX, sbY, sbX + sbW, sbY + sbH, Theme.PANEL_BG);
                g.drawBorder(sbX, sbY, sbW, sbH, searchFocused ? Theme.ACCENT_WHITE : Theme.BORDER);
                String sbText = searchFilter.isEmpty()
                        ? (searchFocused ? "_" : "Search...")
                        : searchFilter + (searchFocused ? "_" : "");
                g.drawText(this.textRenderer, sbText, sbX + 5, sbY + 3, searchFilter.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT_BRIGHT, false);

                for (Category c : Category.values()) {
                    int[] pos = panelPos.get(c);
                    int px = pos[0];
                    int py = pos[1];
                    List<Module> mods = Modules.byCategory(c);
                    int bodyH = computePanelBodyHeight(mods);
                    int totalH = HEADER_H + bodyH;

                    g.fill(px, py, px + PANEL_W, py + totalH, Theme.PANEL_BG);
                    g.drawBorder(px, py, PANEL_W, totalH, Theme.BORDER);
                    g.fill(px, py, px + PANEL_W, py + HEADER_H, Theme.HEADER_BG);
                    g.fill(px, py + HEADER_H - 1, px + PANEL_W, py + HEADER_H, Theme.BORDER);

                    g.drawText(this.textRenderer, c.title, px + 8, py + 3, Theme.TEXT_BRIGHT, false);

                    if (mods.isEmpty()) {
                        g.drawText(this.textRenderer, "No matches", px + 6, py + HEADER_H + 4, Theme.TEXT_MUTED, false);
                        continue;
                    }

                    int ry = py + HEADER_H + 1;
                    for (Module m : mods) {
                        boolean hasSettings = !m.settings.isEmpty();
                        int arrowX = px + PANEL_W - 18;
                        int arrowW = 10;

                        boolean rowHovered = mx >= px + 1 && mx <= px + PANEL_W - 1 && my >= ry && my < ry + ROW_H;
                        boolean arrowHovered = hasSettings && mx >= arrowX && mx <= arrowX + arrowW && my >= ry && my < ry + ROW_H;

                        int rowColor = rowHovered ? Theme.ROW_HOVER : (m.enabled ? Theme.ROW_ACTIVE : Theme.ROW_IDLE);
                        g.fill(px + 1, ry, px + PANEL_W - 1, ry + ROW_H - 1, rowColor);

                        g.drawText(
                                this.textRenderer,
                                m.name,
                                px + 5,
                                ry + 3,
                                m.enabled ? Theme.TEXT_BRIGHT : Theme.TEXT_DIM,
                                false
                        );

                        if (hasSettings) {
                            String arrow = m.expanded ? "v" : ">";
                            g.drawText(
                                    this.textRenderer,
                                    arrow,
                                    arrowX + 2,
                                    ry + 3,
                                    arrowHovered || m.expanded ? Theme.ACCENT_WHITE : Theme.TEXT_DIM,
                                    false
                            );
                        }

                        int dotX = px + PANEL_W - 7;
                        int dotY = ry + 4;
                        g.fill(dotX, dotY, dotX + 5, dotY + 5, m.enabled ? Theme.ACCENT_WHITE : Theme.ROW_IDLE);
                        g.drawBorder(dotX, dotY, 5, 5, m.enabled ? Theme.TEXT_BRIGHT : Theme.TEXT_MUTED);

                        if (arrowHovered) {
                            this.hoveredDesc = m.expanded ? "Hide settings" : "Show settings";
                        } else if (rowHovered) {
                            this.hoveredDesc = m.name + ": " + m.description;
                        }

                        ry += ROW_H;

                        if (m.expanded && hasSettings) {
                            for (Setting s : m.settings) {
                                boolean sHovered = mx >= px + 3 && mx <= px + PANEL_W - 3 && my >= ry && my < ry + SUB_H;
                                g.fill(px + 3, ry, px + PANEL_W - 3, ry + SUB_H - 1, sHovered ? Theme.ROW_HOVER : 0x8814141A);
                                g.drawText(this.textRenderer, s.name, px + 6, ry + 3, Theme.TEXT_DIM, false);

                                String val = s.valueLabel();
                                int vw = this.textRenderer.getWidth(val);
                                g.drawText(this.textRenderer, val, px + PANEL_W - vw - 6, ry + 3, Theme.ACCENT_WHITE, false);

                                if (s instanceof IntSetting is) {
                                    int[] tr = inlineSliderBounds(px, ry);
                                    g.fill(tr[0], tr[1], tr[0] + tr[2], tr[1] + tr[3], Theme.ROW_IDLE);
                                    g.drawBorder(tr[0], tr[1], tr[2], tr[3], Theme.BORDER);
                                    int fillW = (int) Math.round(tr[2] * is.ratio());
                                    g.fill(tr[0], tr[1], tr[0] + fillW, tr[1] + tr[3], Theme.ACCENT_WHITE);
                                }

                                if (sHovered) {
                                    this.hoveredDesc = (s instanceof IntSetting) ? "Drag slider or click to cycle" : "Click to toggle";
                                }
                                ry += SUB_H;
                            }

                            boolean bHovered = mx >= px + 3 && mx <= px + PANEL_W - 3 && my >= ry && my < ry + BIND_H;
                            g.fill(px + 3, ry, px + PANEL_W - 3, ry + BIND_H - 1, bHovered ? Theme.ROW_HOVER : 0x8814141A);
                            g.drawText(this.textRenderer, "Bind", px + 6, ry + 3, Theme.TEXT_DIM, false);
                            String bLabel = (listeningBindModule == m) ? "Press key..." : keyName(m.keybind);
                            g.drawText(this.textRenderer, bLabel, px + PANEL_W - this.textRenderer.getWidth(bLabel) - 6, ry + 3, Theme.ACCENT_WHITE, false);
                            if (bHovered) {
                                this.hoveredDesc = "Click to bind key (RMB to clear)";
                            }
                            ry += BIND_H;
                        }
                    }
                }

                boolean rstHovered = mx >= resetBtnX && mx <= resetBtnX + resetBtnW && my >= resetBtnY && my <= resetBtnY + resetBtnH;
                g.fill(resetBtnX, resetBtnY, resetBtnX + resetBtnW, resetBtnY + resetBtnH, rstHovered ? Theme.ROW_HOVER : Theme.PANEL_BG);
                g.drawBorder(resetBtnX, resetBtnY, resetBtnW, resetBtnH, Theme.BORDER);
                String rstText = "RESET LAYOUT";
                g.drawText(this.textRenderer, rstText, resetBtnX + (resetBtnW - this.textRenderer.getWidth(rstText)) / 2, resetBtnY + 3, Theme.TEXT_BRIGHT, false);

                if (this.hoveredDesc != null) {
                    int tw = this.textRenderer.getWidth(this.hoveredDesc);
                    int tx = Math.min(mx + 8, Math.max(4, this.width - tw - 16));
                    int ty = Math.min(my + 8, Math.max(4, this.height - 20));
                    g.fill(tx, ty, tx + tw + 8, ty + 14, Theme.PANEL_BG);
                    g.drawBorder(tx, ty, tw + 8, 14, Theme.BORDER);
                    g.drawText(this.textRenderer, this.hoveredDesc, tx + 4, ty + 3, Theme.TEXT_BRIGHT, false);
                }
            } catch (Throwable ignored) {
            }
        }

        @Override
        public boolean charTyped(char chr, int modifiers) {
            if (searchFocused && chr >= 32) {
                searchFilter = searchFilter + chr;
                return true;
            }
            return super.charTyped(chr, modifiers);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (listeningBindModule != null) {
                if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_DELETE || keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                    listeningBindModule.keybind = GLFW.GLFW_KEY_UNKNOWN;
                } else {
                    listeningBindModule.keybind = keyCode;
                }
                listeningBindModule = null;
                ConfigManager.save();
                return true;
            }

            if (searchFocused) {
                if (keyCode == GLFW.GLFW_KEY_BACKSPACE && !searchFilter.isEmpty()) {
                    searchFilter = searchFilter.substring(0, searchFilter.length() - 1);
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_ENTER) {
                    searchFocused = false;
                    return true;
                }
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            layoutPanelsIfNeeded();

            int sbW = 136;
            int sbH = 13;
            int sbX = this.width - sbW - 4;
            int sbY = 3;
            if (mx >= sbX && mx <= sbX + sbW && my >= sbY && my <= sbY + sbH) {
                if (button == 1) {
                    searchFilter = "";
                }
                searchFocused = true;
                listeningBindModule = null;
                return true;
            }
            searchFocused = false;

            if (mx >= resetBtnX && mx <= resetBtnX + resetBtnW && my >= resetBtnY && my <= resetBtnY + resetBtnH) {
                int count = Category.values().length;
                int totalW = count * PANEL_W + (count - 1) * GAP;
                int startX = Math.max(4, (this.width - totalW) / 2);
                int startY = Math.max(18, (this.height / 2) - 96);
                int idx = 0;
                for (Category c : Category.values()) {
                    panelPos.put(c, new int[]{startX + idx * (PANEL_W + GAP), startY});
                    idx++;
                }
                for (Module m : Modules.list) {
                    m.expanded = false;
                }
                ConfigManager.save();
                return true;
            }

            for (Category c : Category.values()) {
                int[] pos = panelPos.get(c);
                int px = pos[0];
                int py = pos[1];
                List<Module> mods = Modules.byCategory(c);
                int totalH = HEADER_H + computePanelBodyHeight(mods);

                if (button == 0 && mx >= px && mx <= px + PANEL_W && my >= py && my <= py + HEADER_H) {
                    this.draggingCat = c;
                    this.dragOffsetX = mx - px;
                    this.dragOffsetY = my - py;
                    return true;
                }

                if (mods.isEmpty() || mx < px || mx > px + PANEL_W || my < py + HEADER_H || my > py + totalH) {
                    continue;
                }

                int ry = py + HEADER_H + 1;
                for (Module m : mods) {
                    boolean hasSettings = !m.settings.isEmpty();
                    int arrowX = px + PANEL_W - 18;
                    int arrowW = 10;

                    if (my >= ry && my < ry + ROW_H) {
                        if (hasSettings && mx >= arrowX && mx <= arrowX + arrowW) {
                            m.expanded = !m.expanded;
                            return true;
                        }
                        if (button == 0) {
                            m.toggle();
                            ConfigManager.save();
                            return true;
                        } else if (button == 1 && hasSettings) {
                            m.expanded = !m.expanded;
                            return true;
                        }
                    }

                    ry += ROW_H;

                    if (m.expanded && hasSettings) {
                        for (Setting s : m.settings) {
                            if (my >= ry && my < ry + SUB_H && mx >= px + 3 && mx <= px + PANEL_W - 3) {
                                if (button == 0 && s instanceof IntSetting is) {
                                    int[] tr = inlineSliderBounds(px, ry);
                                    is.setFromRatio((mx - tr[0]) / (double) Math.max(1, tr[2]));
                                    draggingSlider = is;
                                } else {
                                    s.cycle(button == 0);
                                }
                                ConfigManager.save();
                                return true;
                            }
                            ry += SUB_H;
                        }

                        if (my >= ry && my < ry + BIND_H && mx >= px + 3 && mx <= px + PANEL_W - 3) {
                            if (button == 1) {
                                m.keybind = GLFW.GLFW_KEY_UNKNOWN;
                                listeningBindModule = null;
                                ConfigManager.save();
                            } else {
                                listeningBindModule = m;
                            }
                            return true;
                        }
                        ry += BIND_H;
                    }
                }
            }
            return super.mouseClicked(mx, my, button);
        }

        @Override
        public boolean mouseDragged(double mx, double my, int b, double ddx, double ddy) {
            if (this.draggingSlider != null) {
                for (Category c : Category.values()) {
                    int[] pos = panelPos.get(c);
                    int px = pos[0];
                    int py = pos[1];
                    int ry = py + HEADER_H + 1;
                    for (Module m : Modules.byCategory(c)) {
                        ry += ROW_H;
                        if (m.expanded && !m.settings.isEmpty()) {
                            for (Setting s : m.settings) {
                                if (s == this.draggingSlider) {
                                    int[] tr = inlineSliderBounds(px, ry);
                                    this.draggingSlider.setFromRatio((mx - tr[0]) / (double) Math.max(1, tr[2]));
                                    ConfigManager.save();
                                    return true;
                                }
                                ry += SUB_H;
                            }
                            ry += BIND_H;
                        }
                    }
                }
            }
            if (this.draggingCat != null) {
                int[] pos = panelPos.get(this.draggingCat);
                pos[0] = (int) (mx - this.dragOffsetX);
                pos[1] = (int) (my - this.dragOffsetY);
                return true;
            }
            return super.mouseDragged(mx, my, b, ddx, ddy);
        }

        @Override
        public boolean mouseReleased(double mx, double my, int b) {
            this.draggingCat = null;
            this.draggingSlider = null;
            return super.mouseReleased(mx, my, b);
        }

        @Override
        public boolean shouldPause() {
            return false;
        }
    }

    public static class Hud {
        public static void render(DrawContext g, RenderTickCounter tick) {
            try {
                MinecraftClient mc = MinecraftClient.getInstance();
                if (mc == null || mc.player == null || mc.options.hudHidden) {
                    return;
                }
                TextRenderer tr = mc.textRenderer;
                NameProtect np = Modules.get(NameProtect.class);
                String playerTag = (np != null && np.enabled) ? "Hidden" : mc.player.getName().getString();
                String title = DarkClient.NAME + " [" + playerTag + "]  " + mc.getCurrentFps() + " fps";
                int tw = tr.getWidth(title);

                g.fill(4, 4, 14 + tw, 17, Theme.PANEL_BG);
                g.drawBorder(4, 4, 10 + tw, 13, Theme.BORDER);
                g.drawText(tr, title, 8, 7, Theme.TEXT_BRIGHT, false);

                BlockPos bp = mc.player.getBlockPos();
                String dir = cardinalDirection(mc.player.getYaw());
                String coordLine = String.format("Pos: %d, %d, %d [%s]", bp.getX(), bp.getY(), bp.getZ(), dir);
                int cw = tr.getWidth(coordLine);
                g.fill(4, 20, 14 + cw, 32, Theme.PANEL_BG);
                g.drawBorder(4, 20, 10 + cw, 12, Theme.BORDER);
                g.drawText(tr, coordLine, 8, 23, Theme.TEXT_DIM, false);

                int y = 4;
                int sw = mc.getWindow().getScaledWidth();
                for (Module m : Modules.list) {
                    if (!m.enabled) continue;
                    int w = tr.getWidth(m.name);
                    g.fill(sw - w - 12, y, sw - 2, y + 12, Theme.PANEL_BG);
                    g.fill(sw - 4, y, sw - 2, y + 12, Theme.ACCENT_WHITE);
                    g.drawText(tr, m.name, sw - w - 8, y + 2, Theme.TEXT_BRIGHT, false);
                    y += 13;
                }
            } catch (Throwable ignored) {
            }
        }

        private static String cardinalDirection(float yaw) {
            float norm = ((yaw % 360.0f) + 360.0f) % 360.0f;
            if (norm >= 315.0f || norm < 45.0f) return "South";
            if (norm >= 45.0f && norm < 135.0f) return "West";
            if (norm >= 135.0f && norm < 225.0f) return "North";
            return "East";
        }
    }

    public static class Theme {
        public static final int PANEL_BG = 0xA809090B;
        public static final int HEADER_BG = 0xC2121216;
        public static final int ROW_IDLE = 0x660E0E12;
        public static final int ROW_HOVER = 0x99222228;
        public static final int ROW_ACTIVE = 0xB32B2B32;
        public static final int BORDER = 0x55FFFFFF;
        public static final int ACCENT_WHITE = 0xE6FFFFFF;
        public static final int TEXT_BRIGHT = 0xF5FFFFFF;
        public static final int TEXT_DIM = 0xC8D0D0D8;
        public static final int TEXT_MUTED = 0x88888E96;
    }

    public static class Render {
        private static final RenderPipeline PIPE = RenderPipeline.builder()
                .withLocation(Identifier.of("darkclient", "lines"))
                .withVertexShader(Identifier.of("minecraft", "core/rendertype_lines"))
                .withFragmentShader(Identifier.of("minecraft", "core/rendertype_lines"))
                .withBlend(BlendFunction.TRANSLUCENT)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withVertexFormat(VertexFormats.POSITION_COLOR_NORMAL, VertexFormat.DrawMode.LINES)
                .build();
        private static final RenderLayer LAYER = RenderLayer.of(
                "darkclient_lines",
                1536,
                false,
                false,
                PIPE,
                RenderLayer.MultiPhaseParameters.builder()
                        .lineWidth(new RenderPhase.LineWidth(OptionalDouble.of(2.0)))
                        .layering(RenderPhase.VIEW_OFFSET_Z_LAYERING)
                        .build(false)
        );

        public static void onWorldRender(WorldRenderContext ctx) {
            try {
                MinecraftClient mc = MinecraftClient.getInstance();
                if (mc == null || mc.world == null || mc.player == null) {
                    return;
                }
                StorageEsp storage = Modules.get(StorageEsp.class);
                OreEsp oreEsp = Modules.get(OreEsp.class);
                BrokenEsp brokenEsp = Modules.get(BrokenEsp.class);
                PlayerEsp esp = Modules.get(PlayerEsp.class);
                MobEsp mobEsp = Modules.get(MobEsp.class);
                Tracers tracers = Modules.get(Tracers.class);

                boolean sOn = storage != null && storage.enabled;
                boolean oOn = oreEsp != null && oreEsp.enabled;
                boolean bOn = brokenEsp != null && brokenEsp.enabled;
                boolean pOn = esp != null && esp.enabled;
                boolean mOn = mobEsp != null && mobEsp.enabled;
                boolean tOn = tracers != null && tracers.enabled;

                if (!(sOn || oOn || bOn || pOn || mOn || tOn)) {
                    return;
                }
                MatrixStack m = ctx.matrixStack();
                VertexConsumerProvider vcp = ctx.consumers();
                if (m == null || vcp == null || ctx.camera() == null) {
                    return;
                }
                Vec3d cam = ctx.camera().getPos();
                m.push();
                m.translate(-cam.x, -cam.y, -cam.z);
                VertexConsumer vc = vcp.getBuffer(LAYER);
                Vec3d lineStart = cam.add(mc.player.getRotationVec(1.0f));

                if (sOn) {
                    int r = Math.min(storage.chunkRadius.value, mc.options.getViewDistance().getValue());
                    int cx = mc.player.getChunkPos().x;
                    int cz = mc.player.getChunkPos().z;
                    for (int x = cx - r; x <= cx + r; ++x) {
                        for (int z = cz - r; z <= cz + r; ++z) {
                            Chunk c = mc.world.getChunk(x, z, ChunkStatus.FULL, false);
                            if (!(c instanceof WorldChunk wc)) continue;
                            for (BlockEntity be : wc.getBlockEntities().values()) {
                                float[] col = Render.storageColor(be);
                                if (col == null) continue;
                                BlockPos bp = be.getPos();
                                if (storage.boxes.value) {
                                    drawBoxCoords(m, vc, new Box(bp), col[0], col[1], col[2], 1.0f);
                                }
                                if (storage.tracers.value) {
                                    drawLine(m, vc, lineStart, Vec3d.ofCenter(bp), col[0], col[1], col[2]);
                                }
                            }
                        }
                    }
                }

                if (oOn) {
                    for (OreEntry entry : oreEsp.foundOres) {
                        drawBoxCoords(m, vc, new Box(entry.pos), entry.color[0], entry.color[1], entry.color[2], 1.0f);
                    }
                }

                if (bOn) {
                    for (Box box : brokenEsp.detectedBoxes) {
                        drawBoxCoords(m, vc, box, 1.0f, 0.85f, 0.1f, 1.0f);
                    }
                }

                for (Entity e : mc.world.getEntities()) {
                    if (e == null || e == mc.player) continue;
                    if (e instanceof PlayerEntity p) {
                        if (pOn) {
                            drawBoxCoords(m, vc, p.getBoundingBox(), 1.0f, 0.1f, 0.15f, 1.0f);
                        }
                        if (tOn && tracers.players.value) {
                            Vec3d t = p.getPos().add(0.0, p.getHeight() / 2.0f, 0.0);
                            drawLine(m, vc, lineStart, t, 1.0f, 0.12f, 0.16f);
                        }
                    } else if (e instanceof HostileEntity mob) {
                        if (mOn) {
                            drawBoxCoords(m, vc, mob.getBoundingBox(), 1.0f, 0.65f, 0.0f, 1.0f);
                        }
                        if (tOn && tracers.hostiles.value) {
                            Vec3d t = mob.getPos().add(0.0, mob.getHeight() / 2.0f, 0.0);
                            drawLine(m, vc, lineStart, t, 1.0f, 0.65f, 0.0f);
                        }
                    }
                }

                m.pop();
                if (vcp instanceof VertexConsumerProvider.Immediate imm) {
                    imm.draw(LAYER);
                }
            } catch (Throwable ignored) {
            }
        }

        private static void drawBoxCoords(MatrixStack m, VertexConsumer vc, Box box, float r, float g, float b, float a) {
            VertexRendering.drawBox(m, vc, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, r, g, b, a);
        }

        private static void drawLine(MatrixStack m, VertexConsumer vc, Vec3d s, Vec3d t, float r, float g, float b) {
            Vec3d d = t.subtract(s);
            double len = d.length();
            if (len < 1e-4) return;
            Vec3d n = d.multiply(1.0 / len);
            MatrixStack.Entry en = m.peek();
            int ir = (int) (r * 255);
            int ig = (int) (g * 255);
            int ib = (int) (b * 255);
            vc.vertex(en, (float) s.x, (float) s.y, (float) s.z).color(ir, ig, ib, 255).normal(en, (float) n.x, (float) n.y, (float) n.z);
            vc.vertex(en, (float) t.x, (float) t.y, (float) t.z).color(ir, ig, ib, 255).normal(en, (float) n.x, (float) n.y, (float) n.z);
        }

        private static float[] storageColor(BlockEntity be) {
            if (be instanceof ChestBlockEntity) return new float[]{1.0f, 0.15f, 0.15f};
            if (be instanceof BarrelBlockEntity) return new float[]{1.0f, 0.6f, 0.1f};
            if (be instanceof EnderChestBlockEntity) return new float[]{0.7f, 0.2f, 1.0f};
            if (be instanceof ShulkerBoxBlockEntity) return new float[]{0.7f, 0.45f, 0.2f};
            if (be instanceof BeaconBlockEntity) return new float[]{0.1f, 0.95f, 0.95f};
            if (be instanceof BrewingStandBlockEntity) return new float[]{1.0f, 0.4f, 0.8f};
            if (be instanceof FurnaceBlockEntity || be instanceof HopperBlockEntity) return new float[]{0.6f, 0.6f, 0.6f};
            if (be instanceof DispenserBlockEntity || be instanceof DropperBlockEntity) return new float[]{0.5f, 0.7f, 0.9f};
            return null;
        }
    }

    public static class OreEntry {
        public final BlockPos pos;
        public final float[] color;

        public OreEntry(BlockPos pos, float[] color) {
            this.pos = pos;
            this.color = color;
        }
    }

    public static class OreEsp extends Module {
        public final IntSetting radius = new IntSetting("Radius", 16, 8, 28, 4);
        public final IntSetting maxBoxes = new IntSetting("Max Boxes", 140, 40, 260, 20);
        public final List<OreEntry> foundOres = new ArrayList<>();

        public OreEsp() {
            super("Ore ESP", "OreEsp", "Highlights ores around you", Category.BASEFINDING);
            addSetting(radius);
            addSetting(maxBoxes);
        }

        @Override
        public void onDisable() {
            foundOres.clear();
        }

        @Override
        public void onTick() {
            if (mc.player == null || mc.world == null || globalTick % 20 != 0) return;
            List<OreEntry> out = new ArrayList<>();
            BlockPos origin = mc.player.getBlockPos();
            int r = radius.value;
            int minY = Math.max(mc.world.getBottomY() + 1, origin.getY() - 24);
            int maxY = Math.min(mc.world.getTopY(Heightmap.Type.WORLD_SURFACE, origin.getX(), origin.getZ()) - 2, origin.getY() + 16);

            BlockPos.Mutable pos = new BlockPos.Mutable();
            for (int x = origin.getX() - r; x <= origin.getX() + r; x++) {
                for (int z = origin.getZ() - r; z <= origin.getZ() + r; z++) {
                    for (int y = minY; y <= maxY; y++) {
                        pos.set(x, y, z);
                        Block b = mc.world.getBlockState(pos).getBlock();
                        float[] col = oreColor(b);
                        if (col != null) {
                            out.add(new OreEntry(pos.toImmutable(), col));
                            if (out.size() >= maxBoxes.value) {
                                foundOres.clear();
                                foundOres.addAll(out);
                                return;
                            }
                        }
                    }
                }
            }
            foundOres.clear();
            foundOres.addAll(out);
        }

        private float[] oreColor(Block b) {
            if (b == Blocks.DIAMOND_ORE || b == Blocks.DEEPSLATE_DIAMOND_ORE) return new float[]{0.1f, 0.9f, 1.0f};
            if (b == Blocks.EMERALD_ORE || b == Blocks.DEEPSLATE_EMERALD_ORE) return new float[]{0.1f, 0.95f, 0.35f};
            if (b == Blocks.ANCIENT_DEBRIS) return new float[]{0.95f, 0.25f, 0.55f};
            if (b == Blocks.GOLD_ORE || b == Blocks.DEEPSLATE_GOLD_ORE) return new float[]{1.0f, 0.8f, 0.1f};
            if (b == Blocks.IRON_ORE || b == Blocks.DEEPSLATE_IRON_ORE) return new float[]{0.8f, 0.72f, 0.65f};
            return null;
        }
    }

    public static class StorageEsp extends Module {
        public final BoolSetting boxes = new BoolSetting("Boxes", true);
        public final BoolSetting tracers = new BoolSetting("Tracers", true);
        public final IntSetting chunkRadius = new IntSetting("Chunks", 4, 1, 6, 1);

        public StorageEsp() {
            super("Storage ESP", "StorageEsp", "Boxes and tracers on storage blocks", Category.BASEFINDING);
            addSetting(boxes);
            addSetting(tracers);
            addSetting(chunkRadius);
        }
    }

    public static class BrokenEsp extends Module {
        public final IntSetting radius = new IntSetting("Radius", 16, 8, 28, 4);
        public final IntSetting depthBelow = new IntSetting("Depth", 28, 12, 48, 4);
        public final IntSetting minSolidWalls = new IntSetting("Walls", 4, 3, 5, 1);

        public final List<Box> detectedBoxes = new ArrayList<>();
        private int tickCounter;

        public BrokenEsp() {
            super("Broken ESP", "BrokenEsp", "Detects excavated or mined cavities nearby", Category.BASEFINDING);
            addSetting(radius);
            addSetting(depthBelow);
            addSetting(minSolidWalls);
        }

        @Override
        public void onDisable() {
            detectedBoxes.clear();
        }

        @Override
        public void onTick() {
            if (mc.player == null || mc.world == null) return;
            tickCounter++;
            if (tickCounter % 15 != 0) return;

            List<Box> found = new ArrayList<>();
            BlockPos origin = mc.player.getBlockPos();
            int r = radius.value;
            int minY = Math.max(mc.world.getBottomY() + 1, origin.getY() - depthBelow.value);
            int maxY = Math.min(mc.world.getTopY(Heightmap.Type.WORLD_SURFACE, origin.getX(), origin.getZ()) - 2, origin.getY() + 4);

            BlockPos.Mutable pos = new BlockPos.Mutable();
            for (int x = origin.getX() - r; x <= origin.getX() + r; x += 2) {
                for (int z = origin.getZ() - r; z <= origin.getZ() + r; z += 2) {
                    for (int y = minY; y <= maxY; y += 2) {
                        pos.set(x, y, z);
                        if (!mc.world.getBlockState(pos).isAir()) continue;

                        int solid = 0;
                        if (isSolidGround(mc.world.getBlockState(pos.north()))) solid++;
                        if (isSolidGround(mc.world.getBlockState(pos.south()))) solid++;
                        if (isSolidGround(mc.world.getBlockState(pos.east()))) solid++;
                        if (isSolidGround(mc.world.getBlockState(pos.west()))) solid++;
                        if (isSolidGround(mc.world.getBlockState(pos.up()))) solid++;
                        if (isSolidGround(mc.world.getBlockState(pos.down()))) solid++;

                        if (solid >= minSolidWalls.value) {
                            found.add(new Box(x, y, z, x + 2.0, y + 2.0, z + 2.0));
                            if (found.size() >= 180) {
                                detectedBoxes.clear();
                                detectedBoxes.addAll(found);
                                return;
                            }
                        }
                    }
                }
            }
            detectedBoxes.clear();
            detectedBoxes.addAll(found);
        }

        private boolean isSolidGround(BlockState s) {
            return s != null && !s.isAir() && s.isOpaque() && !s.isOf(Blocks.BEDROCK);
        }
    }

    public static class PlayerEsp extends Module {
        public PlayerEsp() { super("Player ESP", "PlayerEsp", "Draws boxes around players", Category.RENDER); }
    }

    public static class MobEsp extends Module {
        public MobEsp() { super("Mob ESP", "MobEsp", "Draws boxes around hostile mobs", Category.RENDER); }
    }

    public static class Tracers extends Module {
        public final BoolSetting players = new BoolSetting("Players", true);
        public final BoolSetting hostiles = new BoolSetting("Hostiles", false);

        public Tracers() {
            super("Tracers", "Tracers", "Draws lines to players or mobs", Category.RENDER);
            addSetting(players);
            addSetting(hostiles);
        }
    }

    public static class Fullbright extends Module {
        public Fullbright() { super("Fullbright", "Fullbright", "Night vision in dark areas", Category.RENDER); }

        @Override
        public void onTick() {
            if (mc.player == null) return;
            mc.player.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, 500, 0, false, false, false));
        }

        @Override
        public void onDisable() {
            if (mc.player != null) mc.player.removeStatusEffect(StatusEffects.NIGHT_VISION);
        }
    }

    public static class FreeLook extends Module {
        private float lockedYaw;
        private float lockedPitch;
        private float lookYawDelta;
        private float lookPitchDelta;
        private boolean initialized;

        public FreeLook() {
            super("FreeLook", "FreeLook", "Look around freely while keeping direction", Category.RENDER);
        }

        @Override
        public void onEnable() {
            initialized = false;
            lookYawDelta = 0.0f;
            lookPitchDelta = 0.0f;
        }

        @Override
        public void onDisable() {
            if (mc.player != null && initialized) {
                mc.player.setYaw(lockedYaw);
                mc.player.setPitch(lockedPitch);
            }
            initialized = false;
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null) return;
            if (!initialized) {
                lockedYaw = player.getYaw();
                lockedPitch = player.getPitch();
                initialized = true;
            }
            float turnStep = 4.5f;
            if (mc.getWindow() != null && mc.currentScreen == null) {
                long h = mc.getWindow().getHandle();
                if (GLFW.glfwGetKey(h, GLFW.GLFW_KEY_LEFT) == GLFW.GLFW_PRESS) lookYawDelta -= turnStep;
                if (GLFW.glfwGetKey(h, GLFW.GLFW_KEY_RIGHT) == GLFW.GLFW_PRESS) lookYawDelta += turnStep;
                if (GLFW.glfwGetKey(h, GLFW.GLFW_KEY_UP) == GLFW.GLFW_PRESS) lookPitchDelta = Math.max(-89.0f, lookPitchDelta - turnStep * 0.7f);
                if (GLFW.glfwGetKey(h, GLFW.GLFW_KEY_DOWN) == GLFW.GLFW_PRESS) lookPitchDelta = Math.min(89.0f, lookPitchDelta + turnStep * 0.7f);
            }
            player.setYaw(lockedYaw + lookYawDelta);
            player.setPitch(MathHelper.clamp(lockedPitch + lookPitchDelta, -90.0f, 90.0f));
        }
    }

    public static class FreeCam extends Module {
        public final IntSetting speed = new IntSetting("Speed", 50, 10, 200, 10);
        public final IntSetting verticalSpeed = new IntSetting("V-Speed", 40, 10, 150, 10);
        private Vec3d anchorPos;

        public FreeCam() {
            super("FreeCam", "FreeCam", "Free movement camera with speed controls", Category.RENDER);
            addSetting(speed);
            addSetting(verticalSpeed);
        }

        @Override
        public void onEnable() {
            if (mc.player != null) {
                anchorPos = mc.player.getPos();
                mc.player.setVelocity(Vec3d.ZERO);
            }
        }

        @Override
        public void onDisable() {
            anchorPos = null;
            if (mc.player != null) {
                mc.player.setVelocity(Vec3d.ZERO);
            }
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.options == null) return;
            if (anchorPos == null) {
                anchorPos = player.getPos();
            }

            double hSpd = speed.value / 100.0;
            double vSpd = verticalSpeed.value / 100.0;

            float forward = 0.0f;
            float strafe = 0.0f;
            if (mc.options.forwardKey.isPressed()) forward += 1.0f;
            if (mc.options.backKey.isPressed()) forward -= 1.0f;
            if (mc.options.leftKey.isPressed()) strafe += 1.0f;
            if (mc.options.rightKey.isPressed()) strafe -= 1.0f;

            double yawRad = Math.toRadians(player.getYaw());
            double sin = Math.sin(yawRad);
            double cos = Math.cos(yawRad);

            double vx = (-sin * forward + cos * strafe) * hSpd;
            double vz = (cos * forward + sin * strafe) * hSpd;
            double vy = 0.0;
            if (mc.options.jumpKey.isPressed()) vy = vSpd;
            else if (mc.options.sneakKey.isPressed()) vy = -vSpd;

            player.setVelocity(vx, vy, vz);
            player.fallDistance = 0.0f;
        }
    }

    public static class BoatFly extends Module {
        public final IntSetting speedPercent = new IntSetting("Ascend %", 45, 15, 85, 5);
        public final IntSetting moveBoost = new IntSetting("Boost %", 120, 100, 180, 10);

        public BoatFly() {
            super("BoatFly", "BoatFly", "Vertical and speed control in boats", Category.MISC);
            addSetting(speedPercent);
            addSetting(moveBoost);
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.world == null) return;
            Entity vehicle = player.getVehicle();
            if (!(vehicle instanceof AbstractBoatEntity)) return;
            Vec3d vel = vehicle.getVelocity();
            double up = speedPercent.value / 100.0;
            double boost = moveBoost.value / 100.0;
            double vy = 0.0;
            if (mc.options.jumpKey.isPressed()) vy = up;
            else if (mc.options.sneakKey.isPressed()) vy = -up * 0.75;
            vehicle.setVelocity(vel.x * boost, vy, vel.z * boost);
            vehicle.fallDistance = 0.0f;
            player.fallDistance = 0.0f;
        }
    }

    public static class Sprint extends Module {
        public Sprint() { super("Sprint", "Sprint", "Automatically sprints when moving forward", Category.MISC); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null) return;
            if (player.forwardSpeed > 0 && !player.horizontalCollision && !player.isSneaking()) {
                player.setSprinting(true);
            }
        }
    }

    public static class AutoWalk extends Module {
        public AutoWalk() { super("AutoWalk", "AutoWalk", "Automatically holds forward movement", Category.MISC); }

        @Override
        public void onTick() {
            if (mc.options != null && mc.options.forwardKey != null) mc.options.forwardKey.setPressed(true);
        }

        @Override
        public void onDisable() {
            if (mc.options != null && mc.options.forwardKey != null) mc.options.forwardKey.setPressed(false);
        }
    }

    public static class AutoMine extends Module {
        public final IntSetting reach = new IntSetting("Reach", 4, 3, 5, 1);
        public final BoolSetting includeBelow = new BoolSetting("Below", false);
        private BlockPos currentTarget;

        public AutoMine() {
            super("AutoMine", "AutoMine", "Continuously mines blocks in reach", Category.MISC);
            addSetting(reach);
            addSetting(includeBelow);
        }

        @Override
        public void onEnable() {
            currentTarget = null;
        }

        @Override
        public void onDisable() {
            currentTarget = null;
            if (mc != null && mc.interactionManager != null) {
                mc.interactionManager.cancelBlockBreaking();
            }
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.world == null || mc.interactionManager == null) return;
            if (mc.currentScreen != null) return;

            BlockPos candidate = pickTargetBlock(player);
            if (candidate == null) {
                if (currentTarget != null) {
                    mc.interactionManager.cancelBlockBreaking();
                    currentTarget = null;
                }
                return;
            }

            if (!candidate.equals(currentTarget)) {
                mc.interactionManager.cancelBlockBreaking();
                currentTarget = candidate.toImmutable();
            }

            Direction side = Direction.getFacing(
                    player.getX() - (currentTarget.getX() + 0.5),
                    player.getEyeY() - (currentTarget.getY() + 0.5),
                    player.getZ() - (currentTarget.getZ() + 0.5)
            );
            mc.interactionManager.updateBlockBreakingProgress(currentTarget, side);
            player.swingHand(Hand.MAIN_HAND);
        }

        private BlockPos pickTargetBlock(ClientPlayerEntity player) {
            double maxDist = reach.value + 0.5;
            if (mc.crosshairTarget != null && mc.crosshairTarget.getType() == HitResult.Type.BLOCK) {
                BlockHitResult bhr = (BlockHitResult) mc.crosshairTarget;
                BlockPos hitPos = bhr.getBlockPos();
                if (isBreakable(hitPos) && player.getEyePos().distanceTo(Vec3d.ofCenter(hitPos)) <= maxDist) {
                    return hitPos;
                }
            }

            if (currentTarget != null && isBreakable(currentTarget)
                    && player.getEyePos().distanceTo(Vec3d.ofCenter(currentTarget)) <= maxDist) {
                return currentTarget;
            }

            BlockPos origin = player.getBlockPos();
            int r = reach.value;
            int minY = includeBelow.value ? -1 : 0;
            int maxY = 2;

            BlockPos bestPos = null;
            double bestScore = Double.MAX_VALUE;
            Vec3d look = player.getRotationVec(1.0f).normalize();
            Vec3d eye = player.getEyePos();

            BlockPos.Mutable pos = new BlockPos.Mutable();
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    for (int dy = minY; dy <= maxY; dy++) {
                        pos.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                        if (!isBreakable(pos)) continue;

                        Vec3d center = Vec3d.ofCenter(pos);
                        double dist = eye.distanceTo(center);
                        if (dist > maxDist) continue;

                        Vec3d toBlock = center.subtract(eye).normalize();
                        double align = look.dotProduct(toBlock);
                        double score = dist - (align * 1.6);
                        if (score < bestScore) {
                            bestScore = score;
                            bestPos = pos.toImmutable();
                        }
                    }
                }
            }
            return bestPos;
        }

        private boolean isBreakable(BlockPos pos) {
            if (mc.world == null || pos == null) return false;
            BlockState state = mc.world.getBlockState(pos);
            if (state.isAir() || state.isLiquid()) return false;
            float hardness = state.getHardness(mc.world, pos);
            return hardness >= 0.0f;
        }
    }

    public static class ElytraGlide extends Module {
        public ElytraGlide() { super("ElytraGlide", "ElytraGlide", "Easier pitch control while gliding", Category.MISC); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || !player.isGliding()) return;
            Vec3d v = player.getVelocity();
            if (mc.options.jumpKey.isPressed()) {
                player.setVelocity(v.x, Math.max(v.y, -0.05), v.z);
            } else if (mc.options.sneakKey.isPressed()) {
                player.setVelocity(v.x, Math.max(v.y - 0.04, -0.5), v.z);
            }
            player.fallDistance = 0.0f;
        }
    }

    public static class Step extends Module {
        public Step() { super("Step", "Step", "Jumps automatically against blocks", Category.MISC); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player != null && player.horizontalCollision && player.isOnGround() && player.forwardSpeed > 0) {
                player.jump();
            }
        }
    }

    public static class SafeWalk extends Module {
        public SafeWalk() { super("SafeWalk", "SafeWalk", "Sneaks near ledges to prevent falling", Category.MISC); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.world == null || mc.options == null) return;
            boolean edge = player.isOnGround() && mc.world.isAir(player.getBlockPos().down());
            mc.options.sneakKey.setPressed(edge);
        }

        @Override
        public void onDisable() {
            if (mc.options != null && mc.options.sneakKey != null) mc.options.sneakKey.setPressed(false);
        }
    }

    public static class AutoJump extends Module {
        public AutoJump() { super("AutoJump", "AutoJump", "Automatically jumps while moving", Category.MISC); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player != null && player.isOnGround() && (player.forwardSpeed != 0 || player.sidewaysSpeed != 0)) {
                player.jump();
            }
        }
    }

    public static class NoSlowdown extends Module {
        public NoSlowdown() { super("NoSlowdown", "NoSlowdown", "Keeps sprinting while moving forward", Category.MISC); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player != null && player.forwardSpeed > 0) {
                player.setSprinting(true);
            }
        }
    }

    public static class AirJump extends Module {
        public AirJump() { super("AirJump", "AirJump", "Allows jumping again mid-air", Category.MISC); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player != null && mc.options != null && mc.options.jumpKey.isPressed() && !player.isOnGround() && globalTick % 5 == 0) {
                player.setVelocity(player.getVelocity().x, 0.42, player.getVelocity().z);
            }
        }
    }

    public static class FastFall extends Module {
        public FastFall() { super("FastFall", "FastFall", "Accelerates downward fall speed", Category.MISC); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player != null && !player.isOnGround() && !player.isGliding() && player.getVelocity().y < -0.15) {
                Vec3d v = player.getVelocity();
                player.setVelocity(v.x, Math.max(v.y - 0.08, -1.6), v.z);
            }
        }
    }

    public static class TriggerBot extends Module {
        public final IntSetting rangeTenths = new IntSetting("Range x0.1", 36, 20, 50, 1);
        public final BoolSetting hostilesOnly = new BoolSetting("Hostiles Only", false);
        public final BoolSetting smoothAim = new BoolSetting("Smooth Aim", true);

        public TriggerBot() {
            super("TriggerBot", "TriggerBot", "Attacks target when cooldown is ready", Category.COMBAT);
            addSetting(rangeTenths);
            addSetting(hostilesOnly);
            addSetting(smoothAim);
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.interactionManager == null || mc.world == null) return;
            if (player.getAttackCooldownProgress(0.5f) < 0.95f) return;

            double maxRange = rangeTenths.value / 10.0;
            Entity target = null;
            if (mc.crosshairTarget instanceof EntityHitResult ehr) {
                target = ehr.getEntity();
            } else if (smoothAim.value) {
                double best = maxRange;
                for (Entity e : mc.world.getEntities()) {
                    if (!(e instanceof LivingEntity living) || !living.isAlive() || e == player) continue;
                    if (hostilesOnly.value && !(living instanceof HostileEntity)) continue;
                    double d = player.distanceTo(e);
                    if (d <= best) {
                        best = d;
                        target = e;
                    }
                }
                if (target != null) {
                    Vec3d diff = target.getEyePos().subtract(player.getEyePos());
                    double horiz = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
                    float yaw = (float) (Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90.0);
                    float pitch = (float) (-Math.toDegrees(Math.atan2(diff.y, horiz)));
                    player.setYaw(MathHelper.lerpAngleDegrees(0.35f, player.getYaw(), yaw));
                    player.setPitch(MathHelper.lerpAngleDegrees(0.35f, player.getPitch(), pitch));
                }
            }

            if (target instanceof LivingEntity living && living.isAlive() && living != player) {
                if (hostilesOnly.value && !(living instanceof HostileEntity)) return;
                if (player.distanceTo(living) <= maxRange) {
                    mc.interactionManager.attackEntity(player, target);
                    player.swingHand(Hand.MAIN_HAND);
                }
            }
        }
    }

    public static class AutoTotem extends Module {
        public final IntSetting delayTicks = new IntSetting("Delay Ticks", 1, 0, 6, 1);

        public AutoTotem() {
            super("AutoTotem", "AutoTotem", "Equips totem of undying into offhand", Category.COMBAT);
            addSetting(delayTicks);
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.interactionManager == null) return;
            if (delayTicks.value > 0 && globalTick % delayTicks.value != 0) return;
            if (player.getOffHandStack().getItem() == Items.TOTEM_OF_UNDYING) return;

            PlayerInventory inv = player.getInventory();
            for (int i = 0; i < inv.size(); i++) {
                ItemStack st = inv.getStack(i);
                if (st.getItem() == Items.TOTEM_OF_UNDYING) {
                    int slot = i < 9 ? i + 36 : i;
                    mc.interactionManager.clickSlot(player.currentScreenHandler.syncId, slot, 0, SlotActionType.PICKUP, player);
                    mc.interactionManager.clickSlot(player.currentScreenHandler.syncId, 45, 0, SlotActionType.PICKUP, player);
                    break;
                }
            }
        }
    }

    public static class AutoArmor extends Module {
        public AutoArmor() { super("AutoArmor", "AutoArmor", "Equips available armor pieces", Category.COMBAT); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.interactionManager == null) return;
            EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
            for (EquipmentSlot slot : slots) {
                if (!player.getEquippedStack(slot).isEmpty()) continue;
                PlayerInventory inv = player.getInventory();
                for (int i = 0; i < 36; i++) {
                    ItemStack st = inv.getStack(i);
                    if (st.isEmpty()) continue;
                    String n = st.getItem().toString().toLowerCase();
                    boolean match = (slot == EquipmentSlot.HEAD && (n.contains("helmet") || n.contains("cap")))
                            || (slot == EquipmentSlot.CHEST && (n.contains("chestplate") || n.contains("tunic") || n.contains("elytra")))
                            || (slot == EquipmentSlot.LEGS && (n.contains("leggings") || n.contains("pants")))
                            || (slot == EquipmentSlot.FEET && n.contains("boots"));
                    if (match) {
                        int srcSlot = i < 9 ? i + 36 : i;
                        mc.interactionManager.clickSlot(player.currentScreenHandler.syncId, srcSlot, 0, SlotActionType.QUICK_MOVE, player);
                        break;
                    }
                }
            }
        }
    }

    public static class AutoEat extends Module {
        public final IntSetting foodThreshold = new IntSetting("Food Level", 14, 4, 18, 2);
        private boolean eatingByAutoEat;

        public AutoEat() {
            super("AutoEat", "AutoEat", "Eats automatically when hunger is low", Category.DONUT);
            addSetting(foodThreshold);
        }

        @Override
        public void onDisable() {
            if (eatingByAutoEat && mc != null && mc.options != null && mc.options.useKey != null) {
                mc.options.useKey.setPressed(false);
            }
            eatingByAutoEat = false;
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.options == null) return;
            if (player.getHungerManager().getFoodLevel() <= foodThreshold.value) {
                ItemStack main = player.getMainHandStack();
                ItemStack off = player.getOffHandStack();
                if (main.getComponents().contains(DataComponentTypes.FOOD) || off.getComponents().contains(DataComponentTypes.FOOD)) {
                    mc.options.useKey.setPressed(true);
                    eatingByAutoEat = true;
                    return;
                }
                for (int i = 0; i < 9; i++) {
                    if (player.getInventory().getStack(i).getComponents().contains(DataComponentTypes.FOOD)) {
                        player.getInventory().setSelectedSlot(i);
                        mc.options.useKey.setPressed(true);
                        eatingByAutoEat = true;
                        return;
                    }
                }
            }
            if (eatingByAutoEat) {
                mc.options.useKey.setPressed(false);
                eatingByAutoEat = false;
            }
        }
    }

    public static class FastPlace extends Module {
        public FastPlace() { super("FastPlace", "FastPlace", "Reduces item use cooldown", Category.MISC); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.options == null || !mc.options.useKey.isPressed() || mc.currentScreen != null) return;
            try {
                for (Field f : MinecraftClient.class.getDeclaredFields()) {
                    if (f.getType() == int.class && f.getName().toLowerCase().contains("cooldown")) {
                        f.setAccessible(true);
                        int cur = f.getInt(mc);
                        if (cur > 1) f.setInt(mc, 1);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public static class AutoClicker extends Module {
        public final IntSetting delayTicks = new IntSetting("Delay Ticks", 8, 4, 20, 1);

        public AutoClicker() {
            super("AutoClicker", "AutoClicker", "Triggers attacks while holding attack key", Category.COMBAT);
            addSetting(delayTicks);
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.options == null || mc.currentScreen != null) return;
            if (mc.options.attackKey.isPressed() && globalTick % Math.max(1, delayTicks.value) == 0) {
                try {
                    Method doAttack = MinecraftClient.class.getDeclaredMethod("doAttack");
                    doAttack.setAccessible(true);
                    doAttack.invoke(mc);
                } catch (Throwable ignored) {
                    player.swingHand(Hand.MAIN_HAND);
                }
            }
        }
    }

    public static class AimAssist extends Module {
        public final IntSetting range = new IntSetting("Range", 5, 3, 8, 1);

        public AimAssist() {
            super("AimAssist", "AimAssist", "Gently turns toward nearby players", Category.COMBAT);
            addSetting(range);
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.world == null || mc.currentScreen != null) return;
            PlayerEntity closest = null;
            double best = range.value;
            for (PlayerEntity p : mc.world.getPlayers()) {
                if (p == player || !p.isAlive()) continue;
                double d = player.distanceTo(p);
                if (d < best) {
                    best = d;
                    closest = p;
                }
            }
            if (closest != null) {
                Vec3d diff = closest.getEyePos().subtract(player.getEyePos());
                double horiz = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
                float yaw = (float) (Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90.0);
                float pitch = (float) (-Math.toDegrees(Math.atan2(diff.y, horiz)));
                player.setYaw(MathHelper.lerpAngleDegrees(0.2f, player.getYaw(), yaw));
                player.setPitch(MathHelper.lerpAngleDegrees(0.2f, player.getPitch(), pitch));
            }
        }
    }

    public static class CritJump extends Module {
        public CritJump() { super("CritJump", "CritJump", "Jumps when aiming at a living target", Category.COMBAT); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player != null && player.isOnGround() && mc.crosshairTarget instanceof EntityHitResult ehr && ehr.getEntity() instanceof LivingEntity) {
                player.jump();
            }
        }
    }

    public static class ShieldGuard extends Module {
        public ShieldGuard() { super("ShieldGuard", "ShieldGuard", "Raises shield when threats are close", Category.COMBAT); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.world == null || mc.options == null) return;
            boolean shield = player.getOffHandStack().getItem() == Items.SHIELD || player.getMainHandStack().getItem() == Items.SHIELD;
            boolean near = false;
            for (Entity e : mc.world.getEntities()) {
                if ((e instanceof HostileEntity || (e instanceof PlayerEntity p && p != player)) && player.distanceTo(e) < 4.5f) {
                    near = true;
                    break;
                }
            }
            mc.options.useKey.setPressed(shield && near);
        }

        @Override
        public void onDisable() {
            if (mc.options != null && mc.options.useKey != null) mc.options.useKey.setPressed(false);
        }
    }

    public static class AutoBow extends Module {
        public AutoBow() { super("AutoBow", "AutoBow", "Selects bow from hotbar when using item", Category.COMBAT); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.options == null || !mc.options.useKey.isPressed()) return;
            if (player.getMainHandStack().getItem() == Items.BOW) return;
            for (int i = 0; i < 9; i++) {
                if (player.getInventory().getStack(i).getItem() == Items.BOW) {
                    player.getInventory().setSelectedSlot(i);
                    break;
                }
            }
        }
    }

    public static class AutoLog extends Module {
        public final IntSetting minHealth = new IntSetting("Min Health", 6, 2, 14, 1);

        public AutoLog() {
            super("AutoLog", "AutoLog", "Disconnects when health drops below threshold", Category.DONUT);
            addSetting(minHealth);
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.world == null || mc.getNetworkHandler() == null) return;
            if (player.isAlive() && player.getHealth() <= minHealth.value) {
                mc.getNetworkHandler().getConnection().disconnect(Text.literal("[DarkClient] AutoLog: Low Health!"));
                this.enabled = false;
            }
        }
    }

    public static class AntiTrap extends Module {
        public AntiTrap() { super("AntiTrap", "AntiTrap", "Resets fall distance and jumps on collision", Category.DONUT); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null) return;
            player.fallDistance = 0.0f;
            if (player.horizontalCollision && player.isOnGround()) player.jump();
        }
    }

    public static class NameProtect extends Module {
        public NameProtect() { super("NameProtect", "NameProtect", "Hides username on HUD", Category.CLIENT); }
    }

    public static class AntiAfk extends Module {
        public AntiAfk() { super("AntiAfk", "AntiAfk", "Periodic slight turn and jump to avoid AFK kick", Category.DONUT); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player != null && globalTick % 140 == 0) {
                player.setYaw(player.getYaw() + 4.0f);
                if (player.isOnGround()) player.jump();
            }
        }
    }

    public static class AutoRespawn extends Module {
        public AutoRespawn() { super("AutoRespawn", "AutoRespawn", "Respawns automatically on death", Category.DONUT); }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player != null && player.isDead()) {
                player.requestRespawn();
            }
        }
    }

    public static class PanicDisconnect extends Module {
        public PanicDisconnect() { super("PanicDC", "PanicDC", "Immediately disconnects from server", Category.DONUT); }

        @Override
        public void onEnable() {
            this.enabled = false;
            if (mc.getNetworkHandler() != null && mc.getNetworkHandler().getConnection() != null) {
                mc.getNetworkHandler().getConnection().disconnect(Text.literal("[DarkClient] Panic Disconnect"));
            }
        }
    }

    public static abstract class Module {
        protected static final MinecraftClient mc = MinecraftClient.getInstance();
        public final String name;
        public final String codeName;
        public final String description;
        public final Category category;
        public final List<Setting> settings = new ArrayList<>();
        public boolean enabled;
        public boolean expanded;
        public int keybind = GLFW.GLFW_KEY_UNKNOWN;

        protected Module(String name, String codeName, String description, Category category) {
            this.name = name;
            this.codeName = codeName;
            this.description = description;
            this.category = category;
        }

        protected void addSetting(Setting s) {
            this.settings.add(s);
        }

        public void toggle() {
            this.enabled = !this.enabled;
            try {
                if (this.enabled) {
                    this.onEnable();
                } else {
                    this.onDisable();
                }
            } catch (Throwable ignored) {
            }
        }

        public void onEnable() {
        }

        public void onDisable() {
        }

        public void onTick() {
        }
    }
}
