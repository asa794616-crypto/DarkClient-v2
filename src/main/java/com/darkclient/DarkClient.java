package com.darkclient;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Random;
import java.util.Set;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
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
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderPhase;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import org.lwjgl.glfw.GLFW;

public class DarkClient implements ClientModInitializer {
    public static final String NAME = "DarkClient";
    private static KeyBinding guiKey;
    private static boolean openGui;

    @Override
    public void onInitializeClient() {
        Modules.init();
        guiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.darkclient.gui",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT,
                "category.darkclient"
        ));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register((LiteralArgumentBuilder) ClientCommandManager.literal("dc").executes(ctx -> {
                    openGui = true;
                    return 1;
                }))
        );
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean pressed = false;
            while (guiKey.wasPressed()) {
                pressed = true;
            }
            if ((pressed || openGui) && mc.currentScreen == null) {
                mc.setScreen(new ClickGui());
            }
            if (openGui && mc.currentScreen != null) {
                openGui = false;
            }
            if (mc.player != null && mc.world != null) {
                Modules.tick();
            }
        });
        WorldRenderEvents.LAST.register(Render::onWorldRender);
        HudRenderCallback.EVENT.register(Hud::render);
    }

    public static class Modules {
        public static final List<Module> list = new ArrayList<>();

        public static void init() {
            list.add(new StorageEsp());
            list.add(new Xray());
            list.add(new PlayerEsp());
            list.add(new Tracers());
            list.add(new Fullbright());
        }

        public static void tick() {
            for (Module m : list) {
                if (!m.enabled) continue;
                m.onTick();
            }
        }

        public static <T extends Module> T get(Class<T> c) {
            for (Module m : list) {
                if (!c.isInstance(m)) continue;
                return (T) m;
            }
            return null;
        }
    }

    public static class ClickGui extends Screen {
        private static final int W = 190;
        private static final int ROW_H = 26;
        private static final int HEAD_H = 34;
        private int x = 30;
        private int y = 30;
        private boolean dragging;
        private double dx;
        private double dy;

        public ClickGui() {
            super(Text.literal(DarkClient.NAME));
        }

        @Override
        public void render(DrawContext g, int mx, int my, float delta) {
            g.fill(0, 0, this.width, this.height, 0xFF000000);
            Random rand = new Random(42);
            for (int i = 0; i < 80; i++) {
                int sx = rand.nextInt(Math.max(1, this.width));
                int sy = rand.nextInt(Math.max(1, this.height));
                int size = rand.nextBoolean() ? 1 : 2;
                g.fill(sx, sy, sx + size, sy + size, 0xFFFFFFFF);
            }
            int h = HEAD_H + ROW_H * Modules.list.size() + 6;
            g.fill(this.x - 1, this.y - 1, this.x + W + 1, this.y + h + 1, Theme.BONE);
            g.fill(this.x, this.y, this.x + W, this.y + h, Theme.BG);
            g.fill(this.x, this.y, this.x + W, this.y + HEAD_H, Theme.HEADER);
            g.fill(this.x, this.y + HEAD_H, this.x + W, this.y + HEAD_H + 1, Theme.BONE);
            Skull.draw(g, this.x + 4, this.y + 4, 3);
            g.drawText(this.textRenderer, DarkClient.NAME.toUpperCase(), this.x + 34, this.y + 9, Theme.BONE, false);
            g.drawText(this.textRenderer, "bones & shadows", this.x + 34, this.y + 20, Theme.MUTED, false);
            int ry = this.y + HEAD_H + 4;
            String hover = null;
            for (Module m : Modules.list) {
                boolean over = mx >= this.x && mx <= this.x + W && my >= ry && my < ry + ROW_H;
                g.fill(this.x + 3, ry, this.x + W - 3, ry + ROW_H - 2, m.enabled ? Theme.ROW_ON : Theme.ROW);
                if (m.enabled) {
                    g.fill(this.x + 3, ry, this.x + 6, ry + ROW_H - 2, Theme.BONE);
                } else if (over) {
                    g.fill(this.x + 3, ry, this.x + 5, ry + ROW_H - 2, Theme.ACCENT);
                }
                g.drawText(this.textRenderer, m.name, this.x + 14, ry + 8, m.enabled ? Theme.TEXT : Theme.MUTED, false);
                g.drawText(this.textRenderer, m.enabled ? "ON" : "OFF", this.x + W - 30, ry + 8, m.enabled ? Theme.ACCENT : Theme.MUTED, false);
                if (over) {
                    hover = m.description;
                }
                ry += ROW_H;
            }
            if (hover != null) {
                int tw = this.textRenderer.getWidth(hover);
                g.fill(mx + 6, my + 6, mx + tw + 16, my + 20, Theme.BG);
                g.drawText(this.textRenderer, hover, mx + 11, my + 9, Theme.TEXT, false);
            }
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            if (mx >= this.x && mx <= this.x + W && my >= this.y && my <= this.y + HEAD_H) {
                this.dragging = true;
                this.dx = mx - this.x;
                this.dy = my - this.y;
                return true;
            }
            int ry = this.y + HEAD_H + 4;
            for (Module m : Modules.list) {
                if (mx >= this.x && mx <= this.x + W && my >= ry && my < ry + ROW_H) {
                    m.toggle();
                    return true;
                }
                ry += ROW_H;
            }
            return super.mouseClicked(mx, my, button);
        }

        @Override
        public boolean mouseDragged(double mx, double my, int b, double ddx, double ddy) {
            if (this.dragging) {
                this.x = (int) (mx - this.dx);
                this.y = (int) (my - this.dy);
                return true;
            }
            return super.mouseDragged(mx, my, b, ddx, ddy);
        }

        @Override
        public boolean mouseReleased(double mx, double my, int b) {
            this.dragging = false;
            return super.mouseReleased(mx, my, b);
        }

        @Override
        public boolean shouldPause() {
            return false;
        }
    }

    public static class Hud {
        public static void render(DrawContext g, RenderTickCounter tick) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null || mc.options.hudHidden) {
                return;
            }
            TextRenderer tr = mc.textRenderer;
            String title = "DarkClient  " + mc.getCurrentFps() + " fps";
            int tw = tr.getWidth(title);
            g.fill(4, 4, 30 + tw + 8, 24, 0xCC0A0A0A);
            g.fill(4, 23, 30 + tw + 8, 24, Theme.BONE);
            Skull.draw(g, 8, 8, 2);
            g.drawText(tr, title, 30, 11, Theme.TEXT, false);
            int y = 4;
            int sw = mc.getWindow().getScaledWidth();
            for (Module m : Modules.list) {
                if (!m.enabled) continue;
                int w = tr.getWidth(m.name);
                g.fill(sw - w - 12, y, sw - 2, y + 12, 0xCC0A0A0A);
                g.fill(sw - 4, y, sw - 2, y + 12, Theme.BONE);
                g.drawText(tr, m.name, sw - w - 8, y + 2, Theme.TEXT, false);
                y += 13;
            }
        }
    }

    public static class Skull {
        private static final String[] PIXELS = new String[]{
                "..XXXX..",
                ".XXXXXX.",
                "XXXXXXXX",
                "XooXXooX",
                "XooXXooX",
                "XXXXXXXX",
                ".X.XX.X.",
                "..XXXX.."
        };

        public static void draw(DrawContext g, int x, int y, int s) {
            for (int r = 0; r < PIXELS.length; ++r) {
                for (int c = 0; c < PIXELS[r].length(); ++c) {
                    char ch = PIXELS[r].charAt(c);
                    if (ch == '.') continue;
                    g.fill(x + c * s, y + r * s, x + (c + 1) * s, y + (r + 1) * s, ch == 'o' ? Theme.ACCENT : Theme.BONE);
                }
            }
        }
    }

    public static class Theme {
        public static final int BG = 0xCC0A0A0A;
        public static final int HEADER = 0xFF1A0000;
        public static final int ROW = 0xFF111111;
        public static final int ROW_ON = 0xFF3A0000;
        public static final int BONE = 0xFFD9D4D3;
        public static final int ACCENT = 0xFFCFF848;
        public static final int TEXT = 0xFFE6E2E0;
        public static final int MUTED = 0xFF6F7073;
    }

    public static class Render {
        private static final RenderPipeline PIPE = RenderPipeline.builder()
                .withLocation("darkclient/lines")
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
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
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.world == null || mc.player == null) {
                return;
            }
            StorageEsp storage = Modules.get(StorageEsp.class);
            PlayerEsp esp = Modules.get(PlayerEsp.class);
            Tracers tracers = Modules.get(Tracers.class);
            if (!(storage.enabled || esp.enabled || tracers.enabled)) {
                return;
            }
            MatrixStack m = ctx.matrixStack();
            VertexConsumerProvider vcp = ctx.consumers();
            if (m == null || vcp == null) {
                return;
            }
            Vec3d cam = ctx.camera().getPos();
            m.push();
            m.translate(-cam.x, -cam.y, -cam.z);
            VertexConsumer vc = vcp.getBuffer(LAYER);
            if (storage.enabled) {
                int r = mc.options.getViewDistance().getValue();
                int cx = mc.player.getChunkPos().x;
                int cz = mc.player.getChunkPos().z;
                for (int x = cx - r; x <= cx + r; ++x) {
                    for (int z = cz - r; z <= cz + r; ++z) {
                        Chunk c = mc.world.getChunk(x, z, ChunkStatus.FULL, false);
                        if (!(c instanceof WorldChunk wc)) continue;
                        for (BlockEntity be : wc.getBlockEntities().values()) {
                            float[] col = Render.storageColor(be);
                            if (col == null) continue;
                            VertexRendering.drawBox(m, vc, new Box(be.getPos()), col[0], col[1], col[2], 1.0f);
                        }
                    }
                }
            }
            for (Entity e : mc.world.getEntities()) {
                if (!(e instanceof PlayerEntity p) || p == mc.player) continue;
                if (esp.enabled) {
                    VertexRendering.drawBox(m, vc, p.getBoundingBox(), 1.0f, 0.1f, 0.15f, 1.0f);
                }
                if (!tracers.enabled) continue;
                Vec3d s = cam.add(mc.player.getRotationVec(1.0f));
                Vec3d t = p.getPos().add(0.0, p.getHeight() / 2.0f, 0.0);
                Vec3d d = t.subtract(s).normalize();
                MatrixStack.Entry en = m.peek();
                vc.vertex(en, (float) s.x, (float) s.y, (float) s.z).color(255, 30, 40, 255).normal(en, (float) d.x, (float) d.y, (float) d.z);
                vc.vertex(en, (float) t.x, (float) t.y, (float) t.z).color(255, 30, 40, 255).normal(en, (float) d.x, (float) d.y, (float) d.z);
            }
            m.pop();
            if (vcp instanceof VertexConsumerProvider.Immediate imm) {
                imm.draw(LAYER);
            }
        }

        private static float[] storageColor(BlockEntity be) {
            if (be instanceof ChestBlockEntity) {
                return new float[]{1.0f, 0.15f, 0.15f};
            }
            if (be instanceof BarrelBlockEntity) {
                return new float[]{1.0f, 0.6f, 0.1f};
            }
            if (be instanceof EnderChestBlockEntity) {
                return new float[]{0.7f, 0.2f, 1.0f};
            }
            if (be instanceof ShulkerBoxBlockEntity) {
                return new float[]{0.7f, 0.45f, 0.2f};
            }
            if (be instanceof BrewingStandBlockEntity) {
                return new float[]{1.0f, 0.4f, 0.8f};
            }
            if (be instanceof FurnaceBlockEntity || be instanceof HopperBlockEntity) {
                return new float[]{0.6f, 0.6f, 0.6f};
            }
            return null;
        }
    }

    public static class Xray extends Module {
        public final Set<Block> blocks = Set.of(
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
        );

        public Xray() {
            super("Xray", "Show only ores");
        }

        @Override
        public void onEnable() {
            if (Xray.mc.worldRenderer != null) {
                Xray.mc.worldRenderer.reload();
            }
        }

        @Override
        public void onDisable() {
            if (Xray.mc.worldRenderer != null) {
                Xray.mc.worldRenderer.reload();
            }
        }
    }

    public static class Fullbright extends Module {
        public Fullbright() {
            super("Fullbright", "See in the dark");
        }

        @Override
        public void onTick() {
            if (Fullbright.mc.player == null) {
                return;
            }
            Fullbright.mc.player.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, 500, 0, false, false, false));
        }

        @Override
        public void onDisable() {
            if (Fullbright.mc.player != null) {
                Fullbright.mc.player.removeStatusEffect(StatusEffects.NIGHT_VISION);
            }
        }
    }

    public static class Tracers extends Module {
        public Tracers() {
            super("Tracers", "Lines pointing to players");
        }
    }

    public static class PlayerEsp extends Module {
        public PlayerEsp() {
            super("Player ESP", "Boxes around players through walls");
        }
    }

    public static class StorageEsp extends Module {
        public StorageEsp() {
            super("Storage ESP", "Chests, barrels, shulkers through walls");
        }
    }

    public static abstract class Module {
        protected static final MinecraftClient mc = MinecraftClient.getInstance();
        public final String name;
        public final String description;
        public boolean enabled;

        protected Module(String name, String description) {
            this.name = name;
            this.description = description;
        }

        public void toggle() {
            this.enabled = !this.enabled;
            if (this.enabled) {
                this.onEnable();
            } else {
                this.onDisable();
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
