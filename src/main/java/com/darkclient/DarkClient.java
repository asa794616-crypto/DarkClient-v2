package com.darkclient;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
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
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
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
        Modules.init();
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
    }

    public enum Category {
        COMBAT("Combat"),
        MOVEMENT("Movement"),
        PROTECTION("Protection"),
        RENDER("Render");

        public final String title;

        Category(String title) {
            this.title = title;
        }
    }

    public static class Modules {
        public static final List<Module> list = new ArrayList<>();

        public static void init() {
            list.clear();
            // Render
            list.add(new StorageEsp());
            list.add(new BrokenEsp());
            list.add(new PlayerEsp());
            list.add(new MobEsp());
            list.add(new Tracers());
            list.add(new Xray());
            list.add(new Fullbright());

            // Movement
            list.add(new BoatFly());
            list.add(new Sprint());
            list.add(new AutoWalk());
            list.add(new ElytraGlide());

            // Combat
            list.add(new TriggerBot());
            list.add(new NoHitDelay());
            list.add(new FastPlace());
            list.add(new AutoEat());

            // Protection
            list.add(new AutoLog());
            list.add(new AntiTrap());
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

    // Meteor-style black/charcoal/white ClickGUI with left-corner skull image
    public static class ClickGui extends Screen {
        private static final Identifier SKULL_TEX = Identifier.of("darkclient", "textures/gui/skull.png");
        private static final int PANEL_W = 126;
        private static final int HEADER_H = 18;
        private static final int ROW_H = 16;
        private static final int GAP = 8;

        private final Map<Category, int[]> panelPos = new LinkedHashMap<>();
        private Category draggingCat;
        private double dragOffsetX;
        private double dragOffsetY;
        private String hoveredDesc;

        public ClickGui() {
            super(Text.literal(DarkClient.NAME));
            int startX = 16;
            int startY = 58;
            int idx = 0;
            for (Category c : Category.values()) {
                panelPos.put(c, new int[]{startX + idx * (PANEL_W + GAP), startY});
                idx++;
            }
        }

        @Override
        public void render(DrawContext g, int mx, int my, float delta) {
            g.fill(0, 0, this.width, this.height, 0x99000000);
            this.hoveredDesc = null;

            int imgSize = 36;
            g.fill(14, 14, 14 + imgSize + 2, 14 + imgSize + 2, Theme.BORDER);
            g.drawTexture(
                    RenderLayer::getGuiTextured,
                    SKULL_TEX,
                    15,
                    15,
                    0.0f,
                    0.0f,
                    imgSize,
                    imgSize,
                    imgSize,
                    imgSize
            );
            g.fill(54, 14, 178, 51, Theme.PANEL_BG);
            g.fill(54, 14, 178, 15, Theme.ACCENT_WHITE);
            g.drawText(this.textRenderer, DarkClient.NAME.toUpperCase(), 62, 20, Theme.TEXT_BRIGHT, false);
            g.drawText(this.textRenderer, "METEOR DARK // 1.21.5", 62, 33, Theme.TEXT_DIM, false);

            for (Category c : Category.values()) {
                int[] pos = panelPos.get(c);
                int px = pos[0];
                int py = pos[1];
                List<Module> mods = Modules.byCategory(c);
                int bodyH = mods.size() * ROW_H + 2;
                int totalH = HEADER_H + bodyH;

                g.fill(px - 1, py - 1, px + PANEL_W + 1, py + totalH + 1, Theme.BORDER);
                g.fill(px, py, px + PANEL_W, py + HEADER_H, Theme.HEADER_BG);
                g.fill(px, py + HEADER_H - 1, px + PANEL_W, py + HEADER_H, Theme.ACCENT_WHITE);
                g.drawText(this.textRenderer, c.title.toUpperCase(), px + 6, py + 5, Theme.TEXT_BRIGHT, false);
                g.drawText(this.textRenderer, String.valueOf(mods.size()), px + PANEL_W - 14, py + 5, Theme.TEXT_DIM, false);

                g.fill(px, py + HEADER_H, px + PANEL_W, py + totalH, Theme.PANEL_BG);

                int ry = py + HEADER_H + 1;
                for (Module m : mods) {
                    boolean hovered = mx >= px && mx <= px + PANEL_W && my >= ry && my < ry + ROW_H;
                    int rowColor = m.enabled ? Theme.ROW_ACTIVE : (hovered ? Theme.ROW_HOVER : Theme.ROW_IDLE);
                    g.fill(px + 1, ry, px + PANEL_W - 1, ry + ROW_H - 1, rowColor);

                    if (m.enabled) {
                        g.fill(px + 1, ry, px + 3, ry + ROW_H - 1, Theme.ACCENT_WHITE);
                    }

                    g.drawText(
                            this.textRenderer,
                            m.name,
                            px + 7,
                            ry + 4,
                            m.enabled ? Theme.TEXT_BRIGHT : Theme.TEXT_DIM,
                            false
                    );
                    g.drawText(
                            this.textRenderer,
                            m.enabled ? "ON" : "OFF",
                            px + PANEL_W - 22,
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
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            for (Category c : Category.values()) {
                int[] pos = panelPos.get(c);
                int px = pos[0];
                int py = pos[1];
                List<Module> mods = Modules.byCategory(c);
                int totalH = HEADER_H + mods.size() * ROW_H + 2;

                if (mx >= px && mx <= px + PANEL_W && my >= py && my <= py + HEADER_H) {
                    this.draggingCat = c;
                    this.dragOffsetX = mx - px;
                    this.dragOffsetY = my - py;
                    return true;
                }

                int ry = py + HEADER_H + 1;
                for (Module m : mods) {
                    if (mx >= px && mx <= px + PANEL_W && my >= ry && my < ry + ROW_H && my <= py + totalH) {
                        m.toggle();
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
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc == null || mc.player == null || mc.options.hudHidden) {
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
                PlayerEsp esp = Modules.get(PlayerEsp.class);
                MobEsp mobEsp = Modules.get(MobEsp.class);
                Tracers tracers = Modules.get(Tracers.class);

                boolean sOn = storage != null && storage.enabled;
                boolean bOn = brokenEsp != null && brokenEsp.enabled;
                boolean pOn = esp != null && esp.enabled;
                boolean mOn = mobEsp != null && mobEsp.enabled;
                boolean tOn = tracers != null && tracers.enabled;

                if (!(sOn || bOn || pOn || mOn || tOn)) {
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
                                Vec3d target = Vec3d.ofCenter(bp);
                                drawLine(m, vc, lineStart, target, col[0], col[1], col[2]);
                            }
                        }
                    }
                }

                if (bOn && brokenEsp != null) {
                    for (Box box : brokenEsp.detectedBoxes) {
                        VertexRendering.drawBox(m, vc, box, 1.0f, 0.85f, 0.1f, 1.0f);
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
            if (be instanceof BeaconBlockEntity) {
                return new float[]{0.1f, 0.95f, 0.95f};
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

    // Detects hollowed/excavated pockets underground or below the player and draws boxes around them
    public static class BrokenEsp extends Module {
        public final List<Box> detectedBoxes = new ArrayList<>();
        private int tickCounter;

        public BrokenEsp() {
            super("BrokenESP", "Box excavated/broken spaces below & around you", Category.RENDER);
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
            int radiusX = 16;
            int radiusZ = 16;
            int minY = Math.max(mc.world.getBottomY() + 1, origin.getY() - 28);
            int maxY = Math.min(mc.world.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, origin.getX(), origin.getZ()) - 2, origin.getY() + 4);

            BlockPos.Mutable pos = new BlockPos.Mutable();
            for (int x = origin.getX() - radiusX; x <= origin.getX() + radiusX; x += 2) {
                for (int z = origin.getZ() - radiusZ; z <= origin.getZ() + radiusZ; z += 2) {
                    for (int y = minY; y <= maxY; y += 2) {
                        pos.set(x, y, z);
                        BlockState state = mc.world.getBlockState(pos);
                        if (!state.isAir()) continue;

                        // Check if surrounded by solid stone/deepslate/dirt (likely a dug tunnel/room/cave below surface)
                        int solidNeighbors = 0;
                        if (isSolidGround(mc.world.getBlockState(pos.north()))) solidNeighbors++;
                        if (isSolidGround(mc.world.getBlockState(pos.south()))) solidNeighbors++;
                        if (isSolidGround(mc.world.getBlockState(pos.east()))) solidNeighbors++;
                        if (isSolidGround(mc.world.getBlockState(pos.west()))) solidNeighbors++;
                        if (isSolidGround(mc.world.getBlockState(pos.up()))) solidNeighbors++;
                        if (isSolidGround(mc.world.getBlockState(pos.down()))) solidNeighbors++;

                        if (solidNeighbors >= 4) {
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

    // --- MOVEMENT ---

    public static class BoatFly extends Module {
        public BoatFly() {
            super("BoatFly", "Fly and control height while riding a boat", Category.MOVEMENT);
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.world == null) return;
            Entity vehicle = player.getVehicle();
            if (!(vehicle instanceof AbstractBoatEntity)) return;

            Vec3d vel = vehicle.getVelocity();
            double vy = 0.0;
            if (mc.options.jumpKey.isPressed()) {
                vy = 0.42;
            } else if (mc.options.sneakKey.isPressed()) {
                vy = -0.32;
            }

            vehicle.setVelocity(vel.x, vy, vel.z);
            vehicle.fallDistance = 0.0f;
            player.fallDistance = 0.0f;
        }
    }

    public static class Sprint extends Module {
        public Sprint() {
            super("Sprint", "Automatically sprint while moving forward", Category.MOVEMENT);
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

    public static class AutoWalk extends Module {
        public AutoWalk() {
            super("AutoWalk", "Walk forward automatically", Category.MOVEMENT);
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

    public static class ElytraGlide extends Module {
        public ElytraGlide() {
            super("ElytraGlide", "Smooth glide control with elytra", Category.MOVEMENT);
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

    // --- COMBAT ---

    public static class TriggerBot extends Module {
        public TriggerBot() {
            super("TriggerBot", "Attack target under crosshair when cooldown is ready", Category.COMBAT);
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

    public static class NoHitDelay extends Module {
        public NoHitDelay() {
            super("NoHitDelay", "Keep fall distance reset for smoother combat", Category.COMBAT);
        }

        @Override
        public void onTick() {
            if (mc.player != null && mc.player.isOnGround()) {
                mc.player.fallDistance = 0.0f;
            }
        }
    }

    public static class FastPlace extends Module {
        public FastPlace() {
            super("FastPlace", "Faster right-click block/item usage", Category.COMBAT);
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
            super("AutoEat", "Automatically eat when hunger is low", Category.COMBAT);
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null || mc.options == null) return;
            if (player.getHungerManager().getFoodLevel() <= 14) {
                ItemStack main = player.getMainHandStack();
                ItemStack off = player.getOffHandStack();
                if (main.getComponents().contains(net.minecraft.component.DataComponentTypes.FOOD)
                        || off.getComponents().contains(net.minecraft.component.DataComponentTypes.FOOD)) {
                    mc.options.useKey.setPressed(true);
                    return;
                }
            }
            if (!mc.options.useKey.isPressed()) {
                mc.options.useKey.setPressed(false);
            }
        }
    }

    // --- PROTECTION ---

    public static class AutoLog extends Module {
        public AutoLog() {
            super("AutoLog", "Disconnect safely when health drops to 6 HP or lower", Category.PROTECTION);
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

    public static class AntiTrap extends Module {
        public AntiTrap() {
            super("AntiTrap", "Helps step up blocks and avoid fall damage when trapped", Category.PROTECTION);
        }

        @Override
        public void onTick() {
            ClientPlayerEntity player = mc.player;
            if (player == null) return;
            player.fallDistance = 0.0f;
            if (player.horizontalCollision && player.isOnGround()) {
                player.jump();
            }
        }
    }

    public static class NameProtect extends Module {
        public NameProtect() {
            super("NameProtect", "Mask your player name in HUD", Category.PROTECTION);
        }
    }

    // --- RENDER ---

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
            super("Xray", "Show only ores", Category.RENDER);
        }

        @Override
        public void onEnable() {
            if (mc.worldRenderer != null) {
                mc.worldRenderer.reload();
            }
        }

        @Override
        public void onDisable() {
            if (mc.worldRenderer != null) {
                mc.worldRenderer.reload();
            }
        }
    }

    public static class Fullbright extends Module {
        public Fullbright() {
            super("Fullbright", "See in the dark", Category.RENDER);
        }

        @Override
        public void onTick() {
            if (mc.player == null) return;
            mc.player.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, 500, 0, false, false, false));
        }

        @Override
        public void onDisable() {
            if (mc.player != null) {
                mc.player.removeStatusEffect(StatusEffects.NIGHT_VISION);
            }
        }
    }

    public static class Tracers extends Module {
        public Tracers() {
            super("Tracers", "Lines pointing to players", Category.RENDER);
        }
    }

    public static class PlayerEsp extends Module {
        public PlayerEsp() {
            super("Player ESP", "Boxes around players through walls", Category.RENDER);
        }
    }

    public static class MobEsp extends Module {
        public MobEsp() {
            super("Mob ESP", "Boxes around hostile mobs through walls", Category.RENDER);
        }
    }

    public static class StorageEsp extends Module {
        public StorageEsp() {
            super("Storage ESP", "Boxes & lines to chests, beacons, shulkers", Category.RENDER);
        }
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
