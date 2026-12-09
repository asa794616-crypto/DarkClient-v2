package com.darkclient;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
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
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.AbstractBoatEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LightType;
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
                    dispatcher.register((LiteralArgumentBuilder) ClientCommandManager.literal("dc").executes(ctx -> {
                        openGui = true;
                        return 1;
                    }))
            );

            ClientTickEvents.END_CLIENT_TICK.register(mc -> {
                if (mc == null) return;
                try {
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
                    if (!key.startsWith("mod.")) continue;
                    String modName = key.substring(4);
                    boolean enabled = Boolean.parseBoolean(val);
                    for (Module m : Modules.list) {
                        if (m.name.equalsIgnoreCase(modName)) {
                            m.enabled = enabled;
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
                lines.add("# DarkClient Full Configuration");
                for (Module m : Modules.list) {
                    lines.add("mod." + m.name + "=" + m.enabled);
                }
                Files.write(CONFIG_PATH, lines, StandardCharsets.UTF_8);
            } catch (IOException ignored) {
            }
        }
    }

    public enum Category {
        COMBAT("Combat"),
        MISC("Misc"),
        DONUT("Donut"),
        BASEFINDING("Basefinding"),
        RENDER("Render"),
        CLIENT("Client");

        public final String title;

        Category(String title) {
            this.title = title;
        }
    }

    public static class Modules {
        public static final List<Module> list = new ArrayList<>();

        public static void init() {
            list.clear();

            // 1. COMBAT
            list.add(new AutoTotem());
            list.add(new AutoHitCrystal());
            list.add(new SpearSwap());
            list.add(new ElytraSwap());
            list.add(new StaticHitboxes());
            list.add(new TotemOffhand());
            list.add(new UseAnchor());
            list.add(new Hitbox());
            list.add(new AnchorMacro());
            list.add(new AutoCrystal());
            list.add(new SafeAnchor());
            list.add(new MaceBomber());
            list.add(new TriggerBot());
            list.add(new ShieldBreaker());
            list.add(new CrystalOptimizer());
            list.add(new MaceSwap());
            list.add(new AutoDoubleHand());
            list.add(new HoverTotem());
            list.add(new NoHitDelay());
            list.add(new AimAssist());
            list.add(new AutoInvTotem());

            // 2. MISC
            list.add(new SkinProtect());
            list.add(new AutoReconnect());
            list.add(new AutoMine());
            list.add(new AutoWalk());
            list.add(new WeatherNotifier());
            list.add(new AutoLoot());
            list.add(new AutoFirework());
            list.add(new CordSnapper());
            list.add(new AutoClicker());
            list.add(new Sprint());
            list.add(new Freecam());
            list.add(new AutoTool());
            list.add(new KeyWindCharge());
            list.add(new KeyPearl());
            list.add(new FastPlace());
            list.add(new AutoEat());
            list.add(new ElytraGlide());
            list.add(new AutoTPA());
            list.add(new AutoLog());
            list.add(new NameProtect());
            list.add(new BoatFly());

            // 3. DONUT
            list.add(new AutoSell());
            list.add(new ChunkFinder());
            list.add(new RTPBaseFinder());
            list.add(new FakePay());
            list.add(new SpawnerProtect());
            list.add(new AntiTrap());
            list.add(new NetheriteFinder());
            list.add(new AuctionSniper());
            list.add(new ItemDropper());
            list.add(new BlockEntityDebug());
            list.add(new PlayerChunks());
            list.add(new PrimeChunkFinder());
            list.add(new TunnelBaseFinder());
            list.add(new AutoShulkerBuy());
            list.add(new AutoSpawnerSell());
            list.add(new FakeStats());
            list.add(new AutoShop());

            // 4. BASEFINDING
            list.add(new SuspiciousESP());
            list.add(new HoleESP());
            list.add(new LightFinder());
            list.add(new SeedChunkFinder());
            list.add(new FiveBFiveChunkFinder());

            // 5. RENDER
            list.add(new PlayerEsp());
            list.add(new MobEsp());
            list.add(new Fullbright());
            list.add(new FreeLook());
            list.add(new BlockESP());
            list.add(new StorageEsp());
            list.add(new BrokenEsp());
            list.add(new TargetHUD());
            list.add(new SpotifyHUD());
            list.add(new RealHitbox());
            list.add(new OreSim());
            list.add(new JumpCircles());
            list.add(new HudModule());
            list.add(new SwingSpeed());
            list.add(new NameTags());
            list.add(new PearlTrajectory());
            list.add(new Tracers());
            list.add(new Xray());

            // 6. CLIENT
            list.add(new ChatMacro());
            list.add(new Friends());
            list.add(new KryptonPlus());
            list.add(new Radio());
            list.add(new DiscordPresence());
            list.add(new Proxy());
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
            for (Module m : list) {
                if (m.category == cat) out.add(m);
            }
            return out;
        }

        public static <T extends Module> T get(Class<T> c) {
            for (Module m : list) {
                if (!c.isInstance(m)) continue;
                return (T) m;
            }
            return null;
        }
    }

    // Meteor-style black/charcoal/white ClickGUI with left-corner skull image & scrolling
    public static class ClickGui extends Screen {
        private static final Identifier SKULL_TEX = Identifier.of("darkclient", "textures/gui/skull.png");
        private static final int PANEL_W = 122;
        private static final int HEADER_H = 18;
        private static final int ROW_H = 15;
        private static final int MAX_ROWS = 14;
        private static final int GAP = 6;

        private final Map<Category, int[]> panelPos = new LinkedHashMap<>();
        private final Map<Category, Integer> panelScroll = new LinkedHashMap<>();
        private Category draggingCat;
        private double dragOffsetX;
        private double dragOffsetY;
        private String hoveredDesc;

        public ClickGui() {
            super(Text.literal(DarkClient.NAME));
            int startX = 12;
            int startY = 56;
            int idx = 0;
            for (Category c : Category.values()) {
                panelPos.put(c, new int[]{startX + idx * (PANEL_W + GAP), startY});
                panelScroll.put(c, 0);
                idx++;
            }
        }

        @Override
        public void render(DrawContext g, int mx, int my, float delta) {
            try {
                g.fill(0, 0, this.width, this.height, 0x99000000);
                this.hoveredDesc = null;

                int imgSize = 36;
                g.fill(12, 12, 12 + imgSize + 2, 12 + imgSize + 2, Theme.BORDER);
                g.drawTexture(
                        RenderLayer::getGuiTextured,
                        SKULL_TEX,
                        13,
                        13,
                        0.0f,
                        0.0f,
                        imgSize,
                        imgSize,
                        imgSize,
                        imgSize
                );
                g.fill(52, 12, 184, 49, Theme.PANEL_BG);
                g.fill(52, 12, 184, 13, Theme.ACCENT_WHITE);
                g.drawText(this.textRenderer, DarkClient.NAME.toUpperCase(), 60, 18, Theme.TEXT_BRIGHT, false);
                g.drawText(this.textRenderer, "METEOR DARK // 1.21.5", 60, 31, Theme.TEXT_DIM, false);

                for (Category c : Category.values()) {
                    int[] pos = panelPos.get(c);
                    int px = pos[0];
                    int py = pos[1];
                    List<Module> mods = Modules.byCategory(c);
                    int visible = Math.min(mods.size(), MAX_ROWS);
                    int maxScroll = Math.max(0, mods.size() - visible);
                    int sc = Math.max(0, Math.min(panelScroll.getOrDefault(c, 0), maxScroll));
                    panelScroll.put(c, sc);

                    int bodyH = visible * ROW_H + 2;
                    int totalH = HEADER_H + bodyH;

                    g.fill(px - 1, py - 1, px + PANEL_W + 1, py + totalH + 1, Theme.BORDER);
                    g.fill(px, py, px + PANEL_W, py + HEADER_H, Theme.HEADER_BG);
                    g.fill(px, py + HEADER_H - 1, px + PANEL_W, py + HEADER_H, Theme.ACCENT_WHITE);
                    g.drawText(this.textRenderer, c.title.toUpperCase(), px + 5, py + 5, Theme.TEXT_BRIGHT, false);
                    g.drawText(this.textRenderer, String.valueOf(mods.size()), px + PANEL_W - 14, py + 5, Theme.TEXT_DIM, false);

                    g.fill(px, py + HEADER_H, px + PANEL_W, py + totalH, Theme.PANEL_BG);

                    int ry = py + HEADER_H + 1;
                    for (int i = sc; i < sc + visible; i++) {
                        Module m = mods.get(i);
                        boolean hovered = mx >= px && mx <= px + PANEL_W && my >= ry && my < ry + ROW_H;
                        int rowColor = m.enabled ? Theme.ROW_ACTIVE : (hovered ? Theme.ROW_HOVER : Theme.ROW_IDLE);
                        g.fill(px + 1, ry, px + PANEL_W - 1, ry + ROW_H - 1, rowColor);

                        if (m.enabled) {
                            g.fill(px + 1, ry, px + 3, ry + ROW_H - 1, Theme.ACCENT_WHITE);
                        }

                        g.drawText(
                                this.textRenderer,
                                m.name,
                                px + 6,
                                ry + 4,
                                m.enabled ? Theme.TEXT_BRIGHT : Theme.TEXT_DIM,
                                false
                        );
                        g.drawText(
                                this.textRenderer,
                                m.enabled ? "ON" : "OFF",
                                px + PANEL_W - 21,
                                ry + 4,
                                m.enabled ? Theme.ACCENT_WHITE : Theme.TEXT_MUTED,
                                false
                        );

                        if (hovered) {
                            this.hoveredDesc = m.name + ": " + m.description;
                        }
                        ry += ROW_H;
                    }
                }

                if (this.hoveredDesc != null) {
                    int tw = this.textRenderer.getWidth(this.hoveredDesc);
                    int tx = Math.min(mx + 8, Math.max(4, this.width - tw - 16));
                    int ty = Math.min(my + 8, Math.max(4, this.height - 20));
                    g.fill(tx - 1, ty - 1, tx + tw + 9, ty + 15, Theme.ACCENT_WHITE);
                    g.fill(tx, ty, tx + tw + 8, ty + 14, Theme.HEADER_BG);
                    g.drawText(this.textRenderer, this.hoveredDesc, tx + 4, ty + 3, Theme.TEXT_BRIGHT, false);
                }
            } catch (Throwable ignored) {
            }
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double hAmount, double vAmount) {
            for (Category c : Category.values()) {
                int[] pos = panelPos.get(c);
                int px = pos[0];
                int py = pos[1];
                List<Module> mods = Modules.byCategory(c);
                int visible = Math.min(mods.size(), MAX_ROWS);
                int maxScroll = Math.max(0, mods.size() - visible);
                int totalH = HEADER_H + visible * ROW_H + 2;
                if (mx >= px && mx <= px + PANEL_W && my >= py && my <= py + totalH && maxScroll > 0) {
                    int cur = panelScroll.getOrDefault(c, 0);
                    if (vAmount < 0 && cur < maxScroll) {
                        panelScroll.put(c, cur + 1);
                        return true;
                    }
                    if (vAmount > 0 && cur > 0) {
                        panelScroll.put(c, cur - 1);
                        return true;
                    }
                }
            }
            return super.mouseScrolled(mx, my, hAmount, vAmount);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            for (Category c : Category.values()) {
                int[] pos = panelPos.get(c);
                int px = pos[0];
                int py = pos[1];
                List<Module> mods = Modules.byCategory(c);
                int visible = Math.min(mods.size(), MAX_ROWS);
                int sc = panelScroll.getOrDefault(c, 0);
                int totalH = HEADER_H + visible * ROW_H + 2;

                if (mx >= px && mx <= px + PANEL_W && my >= py && my <= py + HEADER_H) {
                    this.draggingCat = c;
                    this.dragOffsetX = mx - px;
                    this.dragOffsetY = my - py;
                    return true;
                }

                int ry = py + HEADER_H + 1;
                for (int i = sc; i < sc + visible; i++) {
                    Module m = mods.get(i);
                    if (mx >= px && mx <= px + PANEL_W && my >= ry && my < ry + ROW_H && my <= py + totalH) {
                        m.toggle();
                        ConfigManager.save();
                        return true;
                    }
                    ry += ROW_H;
                }
            }
            return super.mouseClicked(mx, my, button);
        }

        @Override
        public boolean mouseDragged(double mx, double my, int b, double ddx, double ddy) {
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
            return super.mouseReleased(mx, my, b);
        }

        @Override
        public boolean shouldPause() {
            return false;
        }
    }

    public static class Hud {
        private static final Identifier SKULL_TEX = Identifier.of("darkclient", "textures/gui/skull.png");

        public static void render(DrawContext g, RenderTickCounter tick) {
            try {
                MinecraftClient mc = MinecraftClient.getInstance();
                if (mc == null || mc.player == null || mc.options.hudHidden) {
                    return;
                }
                HudModule hm = Modules.get(HudModule.class);
                if (hm != null && !hm.enabled) {
                    return;
                }
                TextRenderer tr = mc.textRenderer;
                NameProtect np = Modules.get(NameProtect.class);
                String playerTag = (np != null && np.enabled) ? "ProtectedUser" : mc.player.getName().getString();
                String title = DarkClient.NAME + " [" + playerTag + "]  " + mc.getCurrentFps() + " fps";
                int tw = tr.getWidth(title);

                g.fill(4, 4, 24 + tw + 8, 22, Theme.PANEL_BG);
                g.fill(4, 21, 24 + tw + 8, 22, Theme.ACCENT_WHITE);
                g.drawTexture(RenderLayer::getGuiTextured, SKULL_TEX, 6, 6, 0.0f, 0.0f, 14, 14, 14, 14);
                g.drawText(tr, title, 24, 9, Theme.TEXT_BRIGHT, false);

                TargetHUD th = Modules.get(TargetHUD.class);
                if (th != null && th.enabled && mc.targetedEntity instanceof LivingEntity target && target != mc.player) {
                    String tInfo = "Target: " + target.getName().getString() + " | HP: " + String.format("%.1f", target.getHealth());
                    int ttw = tr.getWidth(tInfo);
                    int cx = mc.getWindow().getScaledWidth() / 2 - ttw / 2;
                    int cy = mc.getWindow().getScaledHeight() / 2 + 18;
                    g.fill(cx - 4, cy - 2, cx + ttw + 4, cy + 12, Theme.PANEL_BG);
                    g.fill(cx - 4, cy + 11, cx + ttw + 4, cy + 12, Theme.ACCENT_WHITE);
                    g.drawText(tr, tInfo, cx, cy + 1, Theme.TEXT_BRIGHT, false);
                }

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
    }

    public static class Theme {
        public static final int PANEL_BG = 0xE60B0B0D;
        public static final int HEADER_BG = 0xFF141418;
        public static final int ROW_IDLE = 0xFF101013;
        public static final int ROW_HOVER = 0xFF1C1C21;
        public static final int ROW_ACTIVE = 0xFF26262C;
        public static final int BORDER = 0xFF2B2B30;
        public static final int ACCENT_WHITE = 0xFFF2F2F5;
        public static final int TEXT_BRIGHT = 0xFFFFFFFF;
        public static final int TEXT_DIM = 0xFFB8B8C2;
        public static final int TEXT_MUTED = 0xFF6E6E78;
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
                BrokenEsp brokenEsp = Modules.get(BrokenEsp.class);
                HoleESP holeEsp = Modules.get(HoleESP.class);
                PlayerEsp esp = Modules.get(PlayerEsp.class);
                MobEsp mobEsp = Modules.get(MobEsp.class);
                Tracers tracers = Modules.get(Tracers.class);

                boolean sOn = storage != null && storage.enabled;
                boolean bOn = brokenEsp != null && brokenEsp.enabled;
                boolean hOn = holeEsp != null && holeEsp.enabled;
                boolean pOn = esp != null && esp.enabled;
                boolean mOn = mobEsp != null && mobEsp.enabled;
                boolean tOn = tracers != null && tracers.enabled;

                if (!(sOn || bOn || hOn || pOn || mOn || tOn)) {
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
                    int r = Math.min(4, mc.options.getViewDistance().getValue());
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
                                VertexRendering.drawBox(m, vc, new Box(bp), col[0], col[1], col[2], 1.0f);
                                drawLine(m, vc, lineStart, Vec3d.ofCenter(bp), col[0], col[1], col[2]);
                            }
                        }
                    }
                }

                if (bOn && brokenEsp != null) {
                    for (Box box : brokenEsp.detectedBoxes) {
                        VertexRendering.drawBox(m, vc, box, 1.0f, 0.85f, 0.1f, 1.0f);
                    }
                }

                if (hOn && holeEsp != null) {
                    for (Box box : holeEsp.holes) {
                        VertexRendering.drawBox(m, vc, box, 0.2f, 0.9f, 0.5f, 1.0f);
                    }
                }

                for (Entity e : mc.world.getEntities()) {
                    if (e == null || e == mc.player) continue;
                    if (e instanceof PlayerEntity p) {
                        if (pOn) {
                            VertexRendering.drawBox(m, vc, p.getBoundingBox(), 1.0f, 0.1f, 0.15f, 1.0f);
                        }
                        if (tOn) {
                            Vec3d t = p.getPos().add(0.0, p.getHeight() / 2.0f, 0.0);
                            drawLine(m, vc, lineStart, t, 1.0f, 0.12f, 0.16f);
                        }
                    } else if (mOn && e instanceof HostileEntity mob) {
                        VertexRendering.drawBox(m, vc, mob.getBoundingBox(), 1.0f, 0.65f, 0.0f, 1.0f);
                    }
                }

                m.pop();
                if (vcp instanceof VertexConsumerProvider.Immediate imm) {
                    imm.draw(LAYER);
                }
            } catch (Throwable ignored) {
            }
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
            return null;
        }
    }

    // --- 1. COMBAT MODULES ---
    public static class AutoTotem extends Module {
        public AutoTotem() { super("Auto Totem", "Keep totem ready in offhand/inventory", Category.COMBAT); }
    }
    public static class AutoHitCrystal extends Module {
        public AutoHitCrystal() { super("Auto Hit Crystal", "Fast crystal hit helper", Category.COMBAT); }
    }
    public static class SpearSwap extends Module {
        public SpearSwap() { super("Spear Swap", "Quick swap helper for combat", Category.COMBAT); }
    }
    public static class ElytraSwap extends Module {
        public ElytraSwap() { super("Elytra Swap", "Quick chestplate/elytra swap helper", Category.COMBAT); }
    }
    public static class StaticHitboxes extends Module {
        public StaticHitboxes() { super("Static Hitboxes", "Stabilize hitbox view", Category.COMBAT); }
    }
    public static class TotemOffhand extends Module {
        public TotemOffhand() { super("Totem Offhand", "Prefer totem in offhand", Category.COMBAT); }
    }
    public static class UseAnchor extends Module {
        public UseAnchor() { super("Use Anchor", "Quick respawn anchor helper", Category.COMBAT); }
    }
    public static class Hitbox extends Module {
        public Hitbox() { super("Hitbox", "Hitbox display helper", Category.COMBAT); }
    }
    public static class AnchorMacro extends Module {
        public AnchorMacro() { super("Anchor Macro", "Automated anchor sequence helper", Category.COMBAT); }
    }
    public static class AutoCrystal extends Module {
        public AutoCrystal() { super("Auto Crystal", "Crystal combat helper", Category.COMBAT); }
    }
    public static class SafeAnchor extends Module {
        public SafeAnchor() { super("Safe Anchor", "Safer anchor placement guard", Category.COMBAT); }
    }
    public static class MaceBomber extends Module {
        public MaceBomber() {
            super("Mace Bomber", "Reset fall damage for mace attacks", Category.COMBAT);
        }
        @Override
        public void onTick() {
            if (mc.player != null && mc.player.fallDistance > 3.0f) {
                mc.player.fallDistance = 0.0f;
            }
        }
    }
    public static class TriggerBot extends Module {
        public TriggerBot() {
            super("Trigger Bot", "Attack entity under crosshair when ready", Category.COMBAT);
        }
        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.interactionManager == null || mc.crosshairTarget == null) return;
            if (mc.crosshairTarget.getType() != HitResult.Type.ENTITY) return;
            if (player.getAttackCooldownProgress(0.5f) < 0.95f) return;
            Entity target = ((EntityHitResult) mc.crosshairTarget).getEntity();
            if (target instanceof LivingEntity living && living.isAlive() && living != player) {
                mc.interactionManager.attackEntity(player, target);
                player.swingHand(Hand.MAIN_HAND);
            }
        }
    }
    public static class ShieldBreaker extends Module {
        public ShieldBreaker() { super("Shield Breaker", "Axe/shield break helper", Category.COMBAT); }
    }
    public static class CrystalOptimizer extends Module {
        public CrystalOptimizer() { super("Crystal Optimizer", "Reduce crystal combat delay", Category.COMBAT); }
    }
    public static class MaceSwap extends Module {
        public MaceSwap() { super("Mace Swap", "Quick mace swap helper", Category.COMBAT); }
    }
    public static class AutoDoubleHand extends Module {
        public AutoDoubleHand() { super("Auto Double Hand", "Dual-hand combat helper", Category.COMBAT); }
    }
    public static class HoverTotem extends Module {
        public HoverTotem() { super("Hover Totem", "Totem hover indicator", Category.COMBAT); }
    }
    public static class NoHitDelay extends Module {
        public NoHitDelay() {
            super("No Hit Delay", "Smooth hit rhythm", Category.COMBAT);
        }
        @Override
        public void onTick() {
            if (mc.player != null && mc.player.isOnGround()) {
                mc.player.fallDistance = 0.0f;
            }
        }
    }
    public static class AimAssist extends Module {
        public AimAssist() { super("Aim Assist", "Gentle aim assist helper", Category.COMBAT); }
    }
    public static class AutoInvTotem extends Module {
        public AutoInvTotem() { super("Auto Inv Totem", "Inventory totem helper", Category.COMBAT); }
    }

    // --- 2. MISC MODULES ---
    public static class SkinProtect extends Module {
        public SkinProtect() { super("Skin Protect", "Protect skin appearance", Category.MISC); }
    }
    public static class AutoReconnect extends Module {
        public AutoReconnect() { super("Auto Reconnect", "Auto reconnect helper", Category.MISC); }
    }
    public static class AutoMine extends Module {
        public AutoMine() {
            super("Auto Mine", "Auto attack/mine while holding attack", Category.MISC);
        }
        @Override
        public void onTick() {
            if (mc.player != null && mc.interactionManager != null && mc.options != null && mc.options.attackKey.isPressed()) {
                if (mc.crosshairTarget != null && mc.crosshairTarget.getType() == HitResult.Type.BLOCK) {
                    BlockHitResult bhr = (BlockHitResult) mc.crosshairTarget;
                    mc.interactionManager.updateBlockBreakingProgress(bhr.getBlockPos(), bhr.getSide());
                    mc.player.swingHand(Hand.MAIN_HAND);
                }
            }
        }
    }
    public static class AutoWalk extends Module {
        public AutoWalk() {
            super("Auto Walk", "Walk forward automatically", Category.MISC);
        }
        @Override
        public void onTick() {
            if (mc.options != null && mc.options.forwardKey != null) {
                mc.options.forwardKey.setPressed(true);
            }
        }
        @Override
        public void onDisable() {
            if (mc.options != null && mc.options.forwardKey != null) {
                mc.options.forwardKey.setPressed(false);
            }
        }
    }
    public static class WeatherNotifier extends Module {
        private boolean lastRain;
        public WeatherNotifier() { super("Weather Notifier", "Notify on weather changes", Category.MISC); }
        @Override
        public void onTick() {
            if (mc.world == null || mc.player == null) return;
            boolean raining = mc.world.isRaining();
            if (raining != lastRain) {
                lastRain = raining;
                mc.player.sendMessage(Text.literal("[DarkClient] Weather: " + (raining ? "Rain/Storm" : "Clear")), false);
            }
        }
    }
    public static class AutoLoot extends Module {
        public AutoLoot() { super("Auto Loot", "Auto pickup/loot helper", Category.MISC); }
    }
    public static class AutoFirework extends Module {
        public AutoFirework() { super("Auto Firework", "Elytra firework helper", Category.MISC); }
    }
    public static class CordSnapper extends Module {
        public CordSnapper() {
            super("Cord Snapper", "Copy current coordinates on enable", Category.MISC);
        }
        @Override
        public void onEnable() {
            if (mc.player != null) {
                BlockPos p = mc.player.getBlockPos();
                String coords = p.getX() + ", " + p.getY() + ", " + p.getZ();
                mc.keyboard.setClipboard(coords);
                mc.player.sendMessage(Text.literal("[DarkClient] Copied: " + coords), false);
                this.enabled = false;
            }
        }
    }
    public static class AutoClicker extends Module {
        public AutoClicker() {
            super("Auto Clicker", "Click when holding attack", Category.MISC);
        }
        @Override
        public void onTick() {
            if (mc.player != null && mc.interactionManager != null && mc.options != null && mc.options.attackKey.isPressed()) {
                if (mc.player.getAttackCooldownProgress(0.5f) >= 0.9f) {
                    mc.player.swingHand(Hand.MAIN_HAND);
                }
            }
        }
    }
    public static class Sprint extends Module {
        public Sprint() {
            super("Sprint", "Automatically sprint while moving forward", Category.MISC);
        }
        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null) return;
            if (player.forwardSpeed > 0 && !player.horizontalCollision && !player.isSneaking()) {
                player.setSprinting(true);
            }
        }
    }
    public static class Freecam extends Module {
        public Freecam() { super("Freecam", "Freecam camera toggle", Category.MISC); }
    }
    public static class AutoTool extends Module {
        public AutoTool() { super("Auto Tool", "Best tool helper", Category.MISC); }
    }
    public static class KeyWindCharge extends Module {
        public KeyWindCharge() { super("Key Wind Charge", "Quick wind charge helper", Category.MISC); }
    }
    public static class KeyPearl extends Module {
        public KeyPearl() { super("Key Pearl", "Quick ender pearl helper", Category.MISC); }
    }
    public static class FastPlace extends Module {
        public FastPlace() {
            super("Fast Place", "Faster right-click usage", Category.MISC);
        }
        @Override
        public void onTick() {
            if (mc.player != null && mc.options != null && mc.options.useKey.isPressed()) {
                mc.player.fallDistance = Math.min(mc.player.fallDistance, 2.0f);
            }
        }
    }
    public static class AutoEat extends Module {
        public AutoEat() {
            super("Auto Eat", "Eat automatically when hungry", Category.MISC);
        }
        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.options == null) return;
            if (player.getHungerManager().getFoodLevel() <= 14) {
                ItemStack main = player.getMainHandStack();
                ItemStack off = player.getOffHandStack();
                if (main.getComponents().contains(DataComponentTypes.FOOD) || off.getComponents().contains(DataComponentTypes.FOOD)) {
                    mc.options.useKey.setPressed(true);
                    return;
                }
            }
            if (!mc.options.useKey.isPressed()) {
                mc.options.useKey.setPressed(false);
            }
        }
    }
    public static class ElytraGlide extends Module {
        public ElytraGlide() {
            super("Elytra Glide", "Smooth glide control with elytra", Category.MISC);
        }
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
    public static class AutoTPA extends Module {
        public AutoTPA() { super("Auto TPA", "TPA helper module", Category.MISC); }
    }
    public static class AutoLog extends Module {
        public AutoLog() {
            super("Auto Log", "Disconnect safely at 6 HP or lower", Category.MISC);
        }
        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.world == null || mc.getNetworkHandler() == null) return;
            if (player.isAlive() && player.getHealth() <= 6.0f) {
                mc.getNetworkHandler().getConnection().disconnect(Text.literal("[DarkClient] AutoLog: Low Health!"));
                this.enabled = false;
            }
        }
    }
    public static class NameProtect extends Module {
        public NameProtect() { super("Name Protect", "Mask player name in HUD", Category.MISC); }
    }
    public static class BoatFly extends Module {
        public BoatFly() {
            super("BoatFly", "Fly and control height while riding a boat", Category.MISC);
        }
        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.world == null) return;
            Entity vehicle = player.getVehicle();
            if (!(vehicle instanceof AbstractBoatEntity)) return;
            Vec3d vel = vehicle.getVelocity();
            double vy = 0.0;
            if (mc.options.jumpKey.isPressed()) vy = 0.42;
            else if (mc.options.sneakKey.isPressed()) vy = -0.32;
            vehicle.setVelocity(vel.x, vy, vel.z);
            vehicle.fallDistance = 0.0f;
            player.fallDistance = 0.0f;
        }
    }

    // --- 3. DONUT MODULES ---
    public static class AutoSell extends Module {
        public AutoSell() { super("Auto Sell", "Donut auto sell helper", Category.DONUT); }
    }
    public static class ChunkFinder extends Module {
        public ChunkFinder() { super("Chunk Finder", "Scan chunks for activity", Category.DONUT); }
    }
    public static class RTPBaseFinder extends Module {
        public RTPBaseFinder() { super("RTP Base Finder", "Base finding helper after RTP", Category.DONUT); }
    }
    public static class FakePay extends Module {
        public FakePay() { super("Fake Pay", "Local fake pay status toggle", Category.DONUT); }
    }
    public static class SpawnerProtect extends Module {
        public SpawnerProtect() { super("Spawner Protect", "Protect spawner areas safely", Category.DONUT); }
    }
    public static class AntiTrap extends Module {
        public AntiTrap() {
            super("Anti Trap", "Step up blocks & prevent fall damage", Category.DONUT);
        }
        @Override
        public void onTick() {
            if (mc.player == null) return;
            mc.player.fallDistance = 0.0f;
            if (mc.player.horizontalCollision && mc.player.isOnGround()) {
                mc.player.jump();
            }
        }
    }
    public static class NetheriteFinder extends Module {
        public NetheriteFinder() { super("Netherite Finder", "Ancient debris finder helper", Category.DONUT); }
    }
    public static class AuctionSniper extends Module {
        public AuctionSniper() { super("Auction Sniper", "AH sniper helper", Category.DONUT); }
    }
    public static class ItemDropper extends Module {
        public ItemDropper() { super("Item Dropper", "Drop item helper", Category.DONUT); }
    }
    public static class BlockEntityDebug extends Module {
        public BlockEntityDebug() { super("Block Entity Debug", "Inspect nearby block entities", Category.DONUT); }
    }
    public static class PlayerChunks extends Module {
        public PlayerChunks() { super("Player Chunks", "Track loaded player chunks", Category.DONUT); }
    }
    public static class PrimeChunkFinder extends Module {
        public PrimeChunkFinder() { super("Prime Chunk Finder", "Highlight prime chunks", Category.DONUT); }
    }
    public static class TunnelBaseFinder extends Module {
        public TunnelBaseFinder() { super("Tunnel Base Finder", "Detect dug tunnels & bases", Category.DONUT); }
    }
    public static class AutoShulkerBuy extends Module {
        public AutoShulkerBuy() { super("Auto Shulker Buy", "Shulker buy helper", Category.DONUT); }
    }
    public static class AutoSpawnerSell extends Module {
        public AutoSpawnerSell() { super("Auto Spawner Sell", "Spawner sell helper", Category.DONUT); }
    }
    public static class FakeStats extends Module {
        public FakeStats() { super("Fake Stats", "Local stats mask toggle", Category.DONUT); }
    }
    public static class AutoShop extends Module {
        public AutoShop() { super("Auto Shop", "Shop helper module", Category.DONUT); }
    }

    // --- 4. BASEFINDING MODULES ---
    public static class SuspiciousESP extends Module {
        public SuspiciousESP() { super("Suspicious ESP", "Highlight suspicious blocks/areas", Category.BASEFINDING); }
    }
    public static class HoleESP extends Module {
        public final List<Box> holes = new ArrayList<>();
        private int tickCount;
        public HoleESP() { super("Hole ESP", "Highlight safe 1x1 holes nearby", Category.BASEFINDING); }
        @Override
        public void onDisable() { holes.clear(); }
        @Override
        public void onTick() {
            if (mc.player == null || mc.world == null) return;
            tickCount++;
            if (tickCount % 20 != 0) return;
            List<Box> out = new ArrayList<>();
            BlockPos o = mc.player.getBlockPos();
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    for (int dy = -4; dy <= 2; dy++) {
                        BlockPos p = o.add(dx, dy, dz);
                        if (!mc.world.getBlockState(p).isAir() || !mc.world.getBlockState(p.up()).isAir()) continue;
                        if (isSafeWall(mc.world.getBlockState(p.down()))
                                && isSafeWall(mc.world.getBlockState(p.north()))
                                && isSafeWall(mc.world.getBlockState(p.south()))
                                && isSafeWall(mc.world.getBlockState(p.east()))
                                && isSafeWall(mc.world.getBlockState(p.west()))) {
                            out.add(new Box(p));
                            if (out.size() >= 100) {
                                holes.clear();
                                holes.addAll(out);
                                return;
                            }
                        }
                    }
                }
            }
            holes.clear();
            holes.addAll(out);
        }
        private boolean isSafeWall(BlockState s) {
            return s.isOf(Blocks.OBSIDIAN) || s.isOf(Blocks.BEDROCK) || s.isOf(Blocks.CRYING_OBSIDIAN);
        }
    }
    public static class LightFinder extends Module {
        public LightFinder() { super("Light Finder", "Find artificial light sources", Category.BASEFINDING); }
        @Override
        public void onTick() {
            if (mc.player == null || mc.world == null) return;
            int blockLight = mc.world.getLightLevel(LightType.BLOCK, mc.player.getBlockPos());
            if (blockLight >= 12 && mc.world.getTime() % 100 == 0) {
                mc.player.sendMessage(Text.literal("[DarkClient] High artificial light nearby: " + blockLight), false);
            }
        }
    }
    public static class SeedChunkFinder extends Module {
        public SeedChunkFinder() { super("Seed Chunk Finder", "Seed-based chunk check toggle", Category.BASEFINDING); }
    }
    public static class FiveBFiveChunkFinder extends Module {
        public FiveBFiveChunkFinder() { super("5B5 Chunk Finder", "5b5t-style chunk scanner toggle", Category.BASEFINDING); }
    }

    // --- 5. RENDER MODULES ---
    public static class PlayerEsp extends Module {
        public PlayerEsp() { super("Player ESP", "Boxes around players through walls", Category.RENDER); }
    }
    public static class MobEsp extends Module {
        public MobEsp() { super("Mob ESP", "Boxes around hostile mobs through walls", Category.RENDER); }
    }
    public static class Fullbright extends Module {
        public Fullbright() { super("Fullbright", "See clearly in the dark", Category.RENDER); }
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
        public FreeLook() { super("Free Look", "Free camera angle toggle", Category.RENDER); }
    }
    public static class BlockESP extends Module {
        public BlockESP() { super("Block ESP", "Highlight blocks in world", Category.RENDER); }
    }
    public static class StorageEsp extends Module {
        public StorageEsp() { super("Storage ESP", "Boxes & lines to chests, beacons, shulkers", Category.RENDER); }
    }
    public static class BrokenEsp extends Module {
        public final List<Box> detectedBoxes = new ArrayList<>();
        private int tickCounter;
        public BrokenEsp() { super("BrokenESP", "Box excavated/broken spaces below & around you", Category.RENDER); }
        @Override
        public void onDisable() { detectedBoxes.clear(); }
        @Override
        public void onTick() {
            if (mc.player == null || mc.world == null) return;
            tickCounter++;
            if (tickCounter % 15 != 0) return;
            List<Box> found = new ArrayList<>();
            BlockPos origin = mc.player.getBlockPos();
            int r = 16;
            int minY = Math.max(mc.world.getBottomY() + 1, origin.getY() - 28);
            int maxY = Math.min(mc.world.getTopY(Heightmap.Type.WORLD_SURFACE, origin.getX(), origin.getZ()) - 2, origin.getY() + 4);
            BlockPos.Mutable pos = new BlockPos.Mutable();
            for (int x = origin.getX() - r; x <= origin.getX() + r; x += 2) {
                for (int z = origin.getZ() - r; z <= origin.getZ() + r; z += 2) {
                    for (int y = minY; y <= maxY; y += 2) {
                        pos.set(x, y, z);
                        if (!mc.world.getBlockState(pos).isAir()) continue;
                        int solid = 0;
                        if (isSolid(mc.world.getBlockState(pos.north()))) solid++;
                        if (isSolid(mc.world.getBlockState(pos.south()))) solid++;
                        if (isSolid(mc.world.getBlockState(pos.east()))) solid++;
                        if (isSolid(mc.world.getBlockState(pos.west()))) solid++;
                        if (isSolid(mc.world.getBlockState(pos.up()))) solid++;
                        if (isSolid(mc.world.getBlockState(pos.down()))) solid++;
                        if (solid >= 4) {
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
        private boolean isSolid(BlockState s) {
            return s != null && !s.isAir() && s.isOpaque() && !s.isOf(Blocks.BEDROCK);
        }
    }
    public static class TargetHUD extends Module {
        public TargetHUD() { super("Target HUD", "Show target info on screen", Category.RENDER); }
    }
    public static class SpotifyHUD extends Module {
        public SpotifyHUD() { super("Spotify HUD", "Media status HUD toggle", Category.RENDER); }
    }
    public static class RealHitbox extends Module {
        public RealHitbox() { super("Real Hitbox", "Accurate hitbox display", Category.RENDER); }
    }
    public static class OreSim extends Module {
        public OreSim() { super("Ore Sim", "Ore distribution view toggle", Category.RENDER); }
    }
    public static class JumpCircles extends Module {
        public JumpCircles() { super("Jump Circles", "Jump visual ring toggle", Category.RENDER); }
    }
    public static class HudModule extends Module {
        public HudModule() {
            super("HUD", "Toggle client overlay HUD", Category.RENDER);
            this.enabled = true;
        }
    }
    public static class SwingSpeed extends Module {
        public SwingSpeed() { super("Swing Speed", "Hand swing speed toggle", Category.RENDER); }
    }
    public static class NameTags extends Module {
        public NameTags() { super("Name Tags", "Enhanced nametags toggle", Category.RENDER); }
    }
    public static class PearlTrajectory extends Module {
        public PearlTrajectory() { super("Pearl Trajectory", "Pearl path preview toggle", Category.RENDER); }
    }
    public static class Tracers extends Module {
        public Tracers() { super("Tracers", "Lines pointing to players", Category.RENDER); }
    }
    public static class Xray extends Module {
        public final Set<Block> blocks = new HashSet<>(Set.of(
                Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE,
                Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE,
                Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE,
                Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE,
                Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE,
                Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE,
                Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE,
                Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE,
                Blocks.NETHER_GOLD_ORE, Blocks.NETHER_QUARTZ_ORE,
                Blocks.ANCIENT_DEBRIS
        ));
        public Xray() { super("Xray", "Highlight ores in world", Category.RENDER); }
        @Override
        public void onEnable() {
            if (mc.worldRenderer != null) mc.worldRenderer.reload();
        }
        @Override
        public void onDisable() {
            if (mc.worldRenderer != null) mc.worldRenderer.reload();
        }
    }

    // --- 6. CLIENT MODULES ---
    public static class ChatMacro extends Module {
        public ChatMacro() { super("Chat Macro", "Quick chat macro toggle", Category.CLIENT); }
    }
    public static class Friends extends Module {
        public Friends() { super("Friends", "Friends list protection toggle", Category.CLIENT); }
    }
    public static class KryptonPlus extends Module {
        public KryptonPlus() { super("Krypton+", "Network/performance boost toggle", Category.CLIENT); }
    }
    public static class Radio extends Module {
        public Radio() { super("Radio", "In-client radio toggle", Category.CLIENT); }
    }
    public static class DiscordPresence extends Module {
        public DiscordPresence() { super("Discord Presence", "Rich presence status toggle", Category.CLIENT); }
    }
    public static class Proxy extends Module {
        public Proxy() { super("Proxy", "Proxy connection helper toggle", Category.CLIENT); }
    }

    public static abstract class Module {
        protected static final MinecraftClient mc = MinecraftClient.getInstance();
        public final String name;
        public final String description;
        public final Category category;
        public boolean enabled;

        protected Module(String name, String description, Category category) {
            this.name = name;
            this.description = description;
            this.category = category;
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
