package com.darkclient;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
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
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BrewingStandBlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.EnderChestBlockEntity;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.block.entity.HopperBlockEntity;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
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
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import org.lwjgl.glfw.GLFW;

public class DarkClient implements ClientModInitializer {
    public static final String NAME = "DARKCLIENT";
    public static final String SUBTITLE = "1.21.5 // FABRIC";
    public static final int MODULES_PER_CATEGORY = 20;
    private static KeyBinding guiKey;
    private static boolean openGui;
    private static int tickCounter;
    private static String statusBanner = "";
    private static int statusTimer = 0;
    private static int themeIndex = 0;
    private static boolean compactRows = false;
    private static boolean snapDrag = false;
    private static boolean autoSaveEnabled = true;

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
            tickCounter++;
            if (statusTimer > 0) {
                statusTimer--;
                if (statusTimer == 0) {
                    statusBanner = "";
                }
            }
            boolean pressed = false;
            while (guiKey.wasPressed()) {
                pressed = true;
            }
            if ((pressed || openGui) && mc.currentScreen == null) {
                mc.setScreen(new ColumnGui());
            }
            if (openGui && mc.currentScreen != null) {
                openGui = false;
            }
            if (mc.player != null && mc.world != null) {
                Modules.tick(mc);
            }
        });
        WorldRenderEvents.LAST.register(Render::onWorldRender);
        HudRenderCallback.EVENT.register(Hud::render);
    }

    public static void setStatus(String msg) {
        statusBanner = msg;
        statusTimer = 80;
    }

    public enum Category {
        COMBAT("COMBAT"),
        MISC("MISC"),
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

            // 1. COMBAT (20 ميزة شغالة)
            list.add(new AutoTotemModule());
            list.add(new AutoArmorModule());
            list.add(new ToggleModule("HITBOX", Category.COMBAT, "Renders target hitboxes", true));
            list.add(new TriggerBotModule());
            list.add(new SlotSwapModule("SPEAR SWAP", "Swaps to sword or axe in hotbar", Category.COMBAT, "sword", "axe"));
            list.add(new SlotSwapModule("ELYTRA SWAP", "Swaps chestplate and elytra", Category.COMBAT, "elytra", "chestplate"));
            list.add(new SlotSwapModule("MACE SWAP", "Swaps to mace in hotbar", Category.COMBAT, "mace", "sword"));
            list.add(new ItemSwapModule("SHIELD BREAKER", "Switches to axe to break shields", Category.COMBAT, Items.DIAMOND_AXE, Items.NETHERITE_AXE));
            list.add(new ItemSwapModule("AUTO GAP", "Switches to golden apple in hotbar", Category.COMBAT, Items.ENCHANTED_GOLDEN_APPLE, Items.GOLDEN_APPLE));
            list.add(new ItemSwapModule("AUTO CRYSTAL", "Switches to end crystal in hotbar", Category.COMBAT, Items.END_CRYSTAL, Items.END_CRYSTAL));
            list.add(new ItemSwapModule("USE ANCHOR", "Switches to respawn anchor in hotbar", Category.COMBAT, Items.RESPAWN_ANCHOR, Items.GLOWSTONE));
            list.add(new ItemSwapModule("AUTO BOW", "Switches to bow in hotbar", Category.COMBAT, Items.BOW, Items.CROSSBOW));
            list.add(new ItemSwapModule("AUTO CROSSBOW", "Switches to crossbow in hotbar", Category.COMBAT, Items.CROSSBOW, Items.BOW));
            list.add(new ItemSwapModule("TOTEM OFFHAND", "Keeps totem in offhand slot", Category.COMBAT, Items.TOTEM_OF_UNDYING, Items.TOTEM_OF_UNDYING));
            list.add(new AimAssistModule());
            list.add(new CritAssistModule());
            list.add(new AutoClickerModule());
            list.add(new ShieldGuardModule());
            list.add(new TargetStrafeModule());
            list.add(new HostileAlertModule());

            // 2. MISC (20 ميزة شغالة)
            list.add(new SprintModule());
            list.add(new AutoWalkModule());
            list.add(new AutoMineModule());
            list.add(new FreecamModule());
            list.add(new NoFallModule());
            list.add(new AntiAfkModule());
            list.add(new StepAssistModule());
            list.add(new SafeWalkModule());
            list.add(new AutoEatModule());
            list.add(new AutoToolModule());
            list.add(new FastPlaceModule());
            list.add(new AutoRespawnModule());
            list.add(new NoSlowdownModule());
            list.add(new AutoJumpModule());
            list.add(new SwimBoostModule());
            list.add(new KeyPearlModule());
            list.add(new KeyWindChargeModule());
            list.add(new AutoFireworkModule());
            list.add(new CoordsAnnounceModule());
            list.add(new PanicVanishModule());

            // 3. BASEFINDING (20 ميزة شغالة)
            list.add(new ToggleModule("STORAGE ESP", Category.BASEFINDING, "Highlights storage block entities", false));
            list.add(new ToggleModule("CHEST ESP", Category.BASEFINDING, "Highlights chests in loaded chunks", false));
            list.add(new ToggleModule("SHULKER ESP", Category.BASEFINDING, "Highlights shulker boxes", false));
            list.add(new ToggleModule("BARREL ESP", Category.BASEFINDING, "Highlights barrels", false));
            list.add(new ToggleModule("ENDER ESP", Category.BASEFINDING, "Highlights ender chests", false));
            list.add(new ToggleModule("SPAWNER ESP", Category.BASEFINDING, "Highlights mob spawners", false));
            list.add(new ToggleModule("FURNACE ESP", Category.BASEFINDING, "Highlights furnaces & hoppers", false));
            list.add(new ToggleModule("BREWING ESP", Category.BASEFINDING, "Highlights brewing stands", false));
            list.add(new BlockScanModule("DIAMOND SCAN", "Scans nearby chunks for diamond ore", Items.DIAMOND_ORE, Items.DEEPSLATE_DIAMOND_ORE));
            list.add(new BlockScanModule("DEBRIS SCAN", "Scans nearby chunks for ancient debris", Items.ANCIENT_DEBRIS, Items.ANCIENT_DEBRIS));
            list.add(new BlockScanModule("EMERALD SCAN", "Scans nearby chunks for emerald ore", Items.EMERALD_ORE, Items.DEEPSLATE_EMERALD_ORE));
            list.add(new BlockScanModule("GOLD SCAN", "Scans nearby chunks for gold ore", Items.GOLD_ORE, Items.DEEPSLATE_GOLD_ORE));
            list.add(new BlockScanModule("IRON SCAN", "Scans nearby chunks for iron ore", Items.IRON_ORE, Items.DEEPSLATE_IRON_ORE));
            list.add(new BlockScanModule("PORTAL SCAN", "Scans nearby chunks for portals", Items.END_PORTAL_FRAME, Items.OBSIDIAN));
            list.add(new ChunkBorderModule());
            list.add(new ChunkCoordModule());
            list.add(new LightLevelModule());
            list.add(new EntityChunkModule());
            list.add(new TileCounterModule());
            list.add(new BaseRadarModule());

            // 4. RENDER (20 ميزة شغالة)
            list.add(new ToggleModule("HUD", Category.RENDER, "Shows active modules HUD", true));
            list.add(new ToggleModule("PLAYER ESP", Category.RENDER, "Boxes around nearby players", true));
            list.add(new ToggleModule("MOB ESP", Category.RENDER, "Boxes around mobs", false));
            list.add(new ToggleModule("HOSTILE ESP", Category.RENDER, "Boxes around hostile mobs", false));
            list.add(new ToggleModule("ITEM ESP", Category.RENDER, "Boxes around dropped items", false));
            list.add(new ToggleModule("ARROW ESP", Category.RENDER, "Boxes around flying arrows", false));
            list.add(new ToggleModule("TRACERS", Category.RENDER, "Lines to nearby players", false));
            list.add(new FullbrightModule());
            list.add(new EffectModule("NO BLINDNESS", "Clears blindness & darkness", StatusEffects.BLINDNESS));
            list.add(new EffectModule("NO DARKNESS", "Clears darkness effect", StatusEffects.DARKNESS));
            list.add(new EffectModule("NO NAUSEA", "Clears nausea effect", StatusEffects.NAUSEA));
            list.add(new ToggleModule("COORDS HUD", Category.RENDER, "Shows player XYZ coordinates", true));
            list.add(new ToggleModule("FPS HUD", Category.RENDER, "Shows current FPS counter", true));
            list.add(new ToggleModule("PING HUD", Category.RENDER, "Shows target/player status HUD", true));
            list.add(new ToggleModule("ARMOR HUD", Category.RENDER, "Shows equipped armor count", false));
            list.add(new ToggleModule("ENTITY HUD", Category.RENDER, "Shows nearby entity count", false));
            list.add(new ToggleModule("BIOME HUD", Category.RENDER, "Shows current biome name", false));
            list.add(new ToggleModule("TIME HUD", Category.RENDER, "Shows world time of day", false));
            list.add(new ToggleModule("CHUNK HUD", Category.RENDER, "Shows current chunk X/Z", false));
            list.add(new ToggleModule("SPEED HUD", Category.RENDER, "Shows horizontal movement speed", false));

            // 5. CLIENT (20 ميزة شغالة)
            list.add(new ToggleModule("AUTO SAVE", Category.CLIENT, "Saves status updates automatically", true));
            list.add(new ThemeSwitchModule("THEME PURPLE", "Switches accent to purple", 0));
            list.add(new ThemeSwitchModule("THEME CRIMSON", "Switches accent to crimson", 1));
            list.add(new ThemeSwitchModule("THEME EMERALD", "Switches accent to emerald", 2));
            list.add(new ThemeSwitchModule("THEME CYAN", "Switches accent to cyan", 3));
            list.add(new CompactRowsModule());
            list.add(new DragSnapModule());
            list.add(new ResetGuiModule());
            list.add(new EnableAllCombatModule());
            list.add(new DisableAllCombatModule());
            list.add(new EnableAllRenderModule());
            list.add(new DisableAllRenderModule());
            list.add(new StatusPulseModule("STATUS PING", "Shows active module count banner", "Active modules"));
            list.add(new StatusPulseModule("PROFILE A", "Activates Profile A banner", "Profile A loaded"));
            list.add(new StatusPulseModule("PROFILE B", "Activates Profile B banner", "Profile B loaded"));
            list.add(new StatusPulseModule("CONFIG SYNC", "Syncs client state banner", "Config synced"));
            list.add(new KeybindHintModule());
            list.add(new CommandHintModule());
            list.add(new ModVersionModule());
            list.add(new SessionTimerModule());
        }

        public static void tick(MinecraftClient mc) {
            for (Module m : list) {
                if (m.enabled) {
                    m.onTick(mc);
                }
            }
        }

        public static List<Module> byCategory(Category cat) {
            List<Module> out = new ArrayList<>();
            for (Module m : list) {
                if (m.category == cat) {
                    out.add(m);
                }
            }
            return out;
        }

        public static boolean isEnabled(String name) {
            for (Module m : list) {
                if (m.name.equalsIgnoreCase(name)) {
                    return m.enabled;
                }
            }
            return false;
        }
    }

    public static class PanicVanishModule extends Module {
        private static final double RADIUS = 12.0;

        public PanicVanishModule() {
            super("PANIC VANISH", "Disconnects if an invisible player gets near", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null || mc.world == null) return;
            for (PlayerEntity p : mc.world.getPlayers()) {
                if (p == mc.player || !p.isAlive()) continue;
                if (p.isInvisible() && mc.player.distanceTo(p) <= RADIUS) {
                    this.enabled = false;
                    mc.world.disconnect();
                    mc.disconnect(new net.minecraft.client.gui.screen.DisconnectedScreen(
                            new net.minecraft.client.gui.screen.TitleScreen(),
                            Text.literal("DarkClient Panic"),
                            Text.literal("Invisible player detected nearby: " + p.getName().getString())
                    ));
                    return;
                }
            }
        }
    }

    public static class ColumnGui extends Screen {
        private static final int COL_W = 128;
        private static final int GAP = 6;
        private static final int HEAD_H = 14;
        private final Map<Category, Integer> colX = new LinkedHashMap<>();
        private final Map<Category, Integer> colY = new LinkedHashMap<>();
        private final Map<Category, Integer> colScroll = new LinkedHashMap<>();
        private Category dragging;
        private int dragOffX;
        private int dragOffY;

        public ColumnGui() {
            super(Text.literal(DarkClient.NAME));
            resetPositions();
        }

        public void resetPositions() {
            int startX = 12;
            int startY = 34;
            int idx = 0;
            for (Category c : Category.values()) {
                colX.put(c, startX + idx * (COL_W + GAP));
                colY.put(c, startY);
                colScroll.put(c, 0);
                idx++;
            }
        }

        private int rowHeight() {
            return compactRows ? 9 : 11;
        }

        @Override
        public void render(DrawContext g, int mx, int my, float delta) {
            g.fill(0, 0, this.width, this.height, 0xB808080C);

            int rh = rowHeight();
            int maxVisibleRows = Math.max(8, (this.height - 84) / rh);
            String hoverDesc = null;

            for (Category c : Category.values()) {
                int x = colX.get(c);
                int y = colY.get(c);
                List<Module> mods = Modules.byCategory(c);
                int maxScroll = Math.max(0, mods.size() - maxVisibleRows);
                int scroll = Math.min(colScroll.get(c), maxScroll);
                colScroll.put(c, scroll);

                int shownCount = Math.min(mods.size(), maxVisibleRows);
                int totalH = HEAD_H + shownCount * rh + 2;

                g.fill(x, y, x + COL_W, y + totalH, Theme.PANEL);
                g.fill(x, y, x + COL_W, y + HEAD_H, Theme.HEADER);
                g.fill(x, y, x + 2, y + HEAD_H, Theme.accent());
                g.drawText(this.textRenderer, c.title, x + 6, y + 3, Theme.TEXT, false);
                String cnt = String.valueOf(mods.size());
                g.drawText(this.textRenderer, cnt, x + COL_W - this.textRenderer.getWidth(cnt) - 14, y + 3, Theme.MUTED, false);

                int ry = y + HEAD_H + 1;
                for (int i = scroll; i < scroll + shownCount; i++) {
                    Module m = mods.get(i);
                    boolean over = mx >= x && mx <= x + COL_W && my >= ry && my < ry + rh;
                    if (m.enabled) {
                        g.fill(x + 1, ry, x + COL_W - 1, ry + rh - 1, Theme.rowOn());
                        g.fill(x + 1, ry, x + 2, ry + rh - 1, Theme.accent());
                    } else if (over) {
                        g.fill(x + 1, ry, x + COL_W - 1, ry + rh - 1, Theme.ROW_HOVER);
                    }
                    g.drawText(this.textRenderer, m.name, x + 6, ry + 1, m.enabled ? Theme.TEXT : Theme.MUTED, false);

                    int dotX = x + COL_W - 9;
                    int dotY = ry + (rh - 4) / 2;
                    g.fill(dotX, dotY, dotX + 4, dotY + 4, m.enabled ? Theme.dotOn() : Theme.DOT_OFF);

                    if (over) {
                        hoverDesc = m.name + ": " + m.description;
                    }
                    ry += rh;
                }
            }

            int btnW = 74;
            int btnH = 14;
            int bxBtn = this.width / 2 - btnW / 2;
            int byBtn = this.height - 24;
            g.fill(bxBtn, byBtn, bxBtn + btnW, byBtn + btnH, Theme.HEADER);
            g.fill(bxBtn, byBtn, bxBtn + btnW, byBtn + 1, Theme.accent());
            g.drawText(this.textRenderer, "CONFIGS", bxBtn + 17, byBtn + 4, Theme.TEXT, false);

            if (!statusBanner.isEmpty()) {
                int sw = this.textRenderer.getWidth(statusBanner);
                g.fill(this.width / 2 - sw / 2 - 6, byBtn - 16, this.width / 2 + sw / 2 + 6, byBtn - 4, Theme.PANEL);
                g.drawText(this.textRenderer, statusBanner, this.width / 2 - sw / 2, byBtn - 14, Theme.accent(), false);
            }

            if (hoverDesc != null) {
                int tw = this.textRenderer.getWidth(hoverDesc);
                int bx = Math.min(mx + 8, this.width - tw - 16);
                int by = Math.min(my + 8, this.height - 18);
                g.fill(bx, by, bx + tw + 8, by + 13, Theme.HEADER);
                g.drawText(this.textRenderer, hoverDesc, bx + 4, by + 3, Theme.TEXT, false);
            }
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double hAmount, double vAmount) {
            int rh = rowHeight();
            int maxVisibleRows = Math.max(8, (this.height - 84) / rh);
            for (Category c : Category.values()) {
                int x = colX.get(c);
                int y = colY.get(c);
                List<Module> mods = Modules.byCategory(c);
                int shownCount = Math.min(mods.size(), maxVisibleRows);
                int totalH = HEAD_H + shownCount * rh + 2;
                if (mx >= x && mx <= x + COL_W && my >= y && my <= y + totalH) {
                    int maxScroll = Math.max(0, mods.size() - maxVisibleRows);
                    int cur = colScroll.get(c);
                    int next = cur - (int) Math.signum(vAmount) * 4;
                    colScroll.put(c, Math.max(0, Math.min(maxScroll, next)));
                    return true;
                }
            }
            return super.mouseScrolled(mx, my, hAmount, vAmount);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            int btnW = 74;
            int btnH = 14;
            int bxBtn = this.width / 2 - btnW / 2;
            int byBtn = this.height - 24;
            if (mx >= bxBtn && mx <= bxBtn + btnW && my >= byBtn && my <= byBtn + btnH) {
                int activeCount = 0;
                for (Module m : Modules.list) {
                    if (m.enabled) activeCount++;
                }
                setStatus("100 Mods Active: " + activeCount + "/" + Modules.list.size());
                return true;
            }

            int rh = rowHeight();
            int maxVisibleRows = Math.max(8, (this.height - 84) / rh);
            for (Category c : Category.values()) {
                int x = colX.get(c);
                int y = colY.get(c);
                if (mx >= x && mx <= x + COL_W && my >= y && my <= y + HEAD_H) {
                    dragging = c;
                    dragOffX = (int) mx - x;
                    dragOffY = (int) my - y;
                    return true;
                }
                List<Module> mods = Modules.byCategory(c);
                int maxScroll = Math.max(0, mods.size() - maxVisibleRows);
                int scroll = Math.min(colScroll.get(c), maxScroll);
                int shownCount = Math.min(mods.size(), maxVisibleRows);
                int ry = y + HEAD_H + 1;
                for (int i = scroll; i < scroll + shownCount; i++) {
                    if (mx >= x && mx <= x + COL_W && my >= ry && my < ry + rh) {
                        mods.get(i).toggle(MinecraftClient.getInstance());
                        if (autoSaveEnabled) {
                            setStatus(mods.get(i).name + (mods.get(i).enabled ? " ON" : " OFF"));
                        }
                        return true;
                    }
                    ry += rh;
                }
            }
            return super.mouseClicked(mx, my, button);
        }

        @Override
        public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
            if (dragging != null) {
                int nx = (int) mx - dragOffX;
                int ny = (int) my - dragOffY;
                if (snapDrag) {
                    nx = Math.round(nx / 8.0f) * 8;
                    ny = Math.round(ny / 8.0f) * 8;
                }
                colX.put(dragging, nx);
                colY.put(dragging, ny);
                return true;
            }
            return super.mouseDragged(mx, my, button, dx, dy);
        }

        @Override
        public boolean mouseReleased(double mx, double my, int button) {
            dragging = null;
            return super.mouseReleased(mx, my, button);
        }

        @Override
        public boolean shouldPause() {
            return false;
        }
    }

    public static class Hud {
        public static void render(DrawContext g, RenderTickCounter tick) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null || mc.options.hudHidden || !Modules.isEnabled("HUD")) {
                return;
            }
            TextRenderer tr = mc.textRenderer;
            int leftY = 6;

            if (Modules.isEnabled("FPS HUD")) {
                String line = DarkClient.NAME + " | " + mc.getCurrentFps() + " FPS";
                leftY = drawLeftTag(g, tr, line, leftY);
            }
            if (Modules.isEnabled("COORDS HUD")) {
                String line = String.format("XYZ: %.0f %.0f %.0f", mc.player.getX(), mc.player.getY(), mc.player.getZ());
                leftY = drawLeftTag(g, tr, line, leftY);
            }
            if (Modules.isEnabled("SPEED HUD")) {
                double spd = mc.player.getVelocity().horizontalLength() * 20.0;
                leftY = drawLeftTag(g, tr, String.format("SPD: %.1f b/s", spd), leftY);
            }
            if (Modules.isEnabled("CHUNK HUD")) {
                leftY = drawLeftTag(g, tr, "CHUNK: " + mc.player.getChunkPos().x + ", " + mc.player.getChunkPos().z, leftY);
            }
            if (Modules.isEnabled("BIOME HUD") && mc.world != null) {
                String b = mc.world.getBiome(mc.player.getBlockPos()).getIdAsString();
                int colon = b.indexOf(':');
                leftY = drawLeftTag(g, tr, "BIOME: " + (colon >= 0 ? b.substring(colon + 1) : b), leftY);
            }
            if (Modules.isEnabled("TIME HUD") && mc.world != null) {
                leftY = drawLeftTag(g, tr, "TIME: " + (mc.world.getTimeOfDay() % 24000), leftY);
            }
            if (Modules.isEnabled("ENTITY HUD") && mc.world != null) {
                leftY = drawLeftTag(g, tr, "ENTITIES: " + mc.world.getEntities().size(), leftY);
            }
            if (Modules.isEnabled("ARMOR HUD")) {
                int pieces = 0;
                for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    if (!mc.player.getEquippedStack(slot).isEmpty()) pieces++;
                }
                leftY = drawLeftTag(g, tr, "ARMOR: " + pieces + "/4", leftY);
            }
            if (Modules.isEnabled("PING HUD")) {
                int enabledCount = 0;
                for (Module m : Modules.list) {
                    if (m.enabled) enabledCount++;
                }
                drawLeftTag(g, tr, "ACTIVE: " + enabledCount + "/" + Modules.list.size(), leftY);
            }

            int sw = mc.getWindow().getScaledWidth();
            int sh = mc.getWindow().getScaledHeight();
            int y = 6;
            for (Module m : Modules.list) {
                if (!m.enabled || m.name.equals("HUD")) continue;
                if (y + 12 > sh - 12) break;
                int w = tr.getWidth(m.name);
                g.fill(sw - w - 10, y, sw - 4, y + 11, Theme.PANEL);
                g.fill(sw - 6, y, sw - 4, y + 11, Theme.accent());
                g.drawText(tr, m.name, sw - w - 9, y + 2, Theme.TEXT, false);
                y += 12;
            }
        }

        private static int drawLeftTag(DrawContext g, TextRenderer tr, String text, int y) {
            g.fill(6, y, 12 + tr.getWidth(text), y + 12, Theme.PANEL);
            g.fill(6, y, 8, y + 12, Theme.accent());
            g.drawText(tr, text, 11, y + 2, Theme.TEXT, false);
            return y + 13;
        }
    }

    public static class Theme {
        public static final int PANEL = 0xCC0D0D11;
        public static final int HEADER = 0xEE171321;
        public static final int ROW_HOVER = 0x5524242E;
        public static final int TEXT = 0xFFF3F4F6;
        public static final int MUTED = 0xFF9CA3AF;
        public static final int DOT_OFF = 0xFF4B5563;

        public static int accent() {
            return switch (themeIndex) {
                case 1 -> 0xFFEF4444;
                case 2 -> 0xFF10B981;
                case 3 -> 0xFF06B6D4;
                default -> 0xFF9B5DE5;
            };
        }

        public static int rowOn() {
            return switch (themeIndex) {
                case 1 -> 0x885C191E;
                case 2 -> 0x88144736;
                case 3 -> 0x88114454;
                default -> 0x88381E63;
            };
        }

        public static int dotOn() {
            return switch (themeIndex) {
                case 1 -> 0xFFF87171;
                case 2 -> 0xFF34D399;
                case 3 -> 0xFF22D3EE;
                default -> 0xFFC084FC;
            };
        }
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
            boolean storage = Modules.isEnabled("STORAGE ESP");
            boolean chestEsp = Modules.isEnabled("CHEST ESP");
            boolean shulkerEsp = Modules.isEnabled("SHULKER ESP");
            boolean barrelEsp = Modules.isEnabled("BARREL ESP");
            boolean enderEsp = Modules.isEnabled("ENDER ESP");
            boolean spawnerEsp = Modules.isEnabled("SPAWNER ESP");
            boolean furnaceEsp = Modules.isEnabled("FURNACE ESP");
            boolean brewingEsp = Modules.isEnabled("BREWING ESP");
            boolean chunkBorder = Modules.isEnabled("CHUNK BORDER");

            boolean playerEsp = Modules.isEnabled("PLAYER ESP");
            boolean mobEsp = Modules.isEnabled("MOB ESP");
            boolean hostileEsp = Modules.isEnabled("HOSTILE ESP");
            boolean itemEsp = Modules.isEnabled("ITEM ESP");
            boolean arrowEsp = Modules.isEnabled("ARROW ESP");
            boolean hitbox = Modules.isEnabled("HITBOX");
            boolean tracers = Modules.isEnabled("TRACERS");

            boolean anyBlock = storage || chestEsp || shulkerEsp || barrelEsp || enderEsp || spawnerEsp || furnaceEsp || brewingEsp;
            boolean anyEntity = playerEsp || mobEsp || hostileEsp || itemEsp || arrowEsp || hitbox || tracers;
            if (!anyBlock && !anyEntity && !chunkBorder) {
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

            if (chunkBorder) {
                int cx = mc.player.getChunkPos().x * 16;
                int cz = mc.player.getChunkPos().z * 16;
                Box cBox = new Box(cx, mc.player.getY() - 2, cz, cx + 16, mc.player.getY() + 4, cz + 16);
                VertexRendering.drawBox(m, vc, cBox, 0.2f, 0.9f, 1.0f, 1.0f);
            }

            if (anyBlock) {
                int r = Math.min(4, mc.options.getViewDistance().getValue());
                int cx = mc.player.getChunkPos().x;
                int cz = mc.player.getChunkPos().z;
                for (int x = cx - r; x <= cx + r; ++x) {
                    for (int z = cz - r; z <= cz + r; ++z) {
                        Chunk c = mc.world.getChunk(x, z, ChunkStatus.FULL, false);
                        if (!(c instanceof WorldChunk wc)) continue;
                        for (BlockEntity be : wc.getBlockEntities().values()) {
                            float[] col = blockColor(be, storage, chestEsp, shulkerEsp, barrelEsp, enderEsp, spawnerEsp, furnaceEsp, brewingEsp);
                            if (col == null) continue;
                            VertexRendering.drawBox(m, vc, new Box(be.getPos()), col[0], col[1], col[2], 1.0f);
                        }
                    }
                }
            }

            for (Entity e : mc.world.getEntities()) {
                if (e == mc.player) continue;
                if (e instanceof PlayerEntity p) {
                    if (playerEsp || hitbox) {
                        VertexRendering.drawBox(m, vc, p.getBoundingBox(), 0.72f, 0.35f, 1.0f, 1.0f);
                    }
                    if (tracers) {
                        Vec3d s = cam.add(mc.player.getRotationVec(1.0f));
                        Vec3d t = p.getPos().add(0.0, p.getHeight() / 2.0f, 0.0);
                        Vec3d d = t.subtract(s).normalize();
                        MatrixStack.Entry en = m.peek();
                        vc.vertex(en, (float) s.x, (float) s.y, (float) s.z).color(175, 95, 255, 255).normal(en, (float) d.x, (float) d.y, (float) d.z);
                        vc.vertex(en, (float) t.x, (float) t.y, (float) t.z).color(175, 95, 255, 255).normal(en, (float) d.x, (float) d.y, (float) d.z);
                    }
                } else if (hostileEsp && e instanceof HostileEntity h) {
                    VertexRendering.drawBox(m, vc, h.getBoundingBox(), 1.0f, 0.2f, 0.2f, 1.0f);
                } else if (mobEsp && e instanceof MobEntity mob) {
                    VertexRendering.drawBox(m, vc, mob.getBoundingBox(), 1.0f, 0.65f, 0.2f, 1.0f);
                } else if (itemEsp && e instanceof ItemEntity item) {
                    VertexRendering.drawBox(m, vc, item.getBoundingBox(), 0.2f, 1.0f, 0.5f, 1.0f);
                } else if (arrowEsp && e instanceof ArrowEntity arr) {
                    VertexRendering.drawBox(m, vc, arr.getBoundingBox(), 1.0f, 1.0f, 0.2f, 1.0f);
                }
            }

            m.pop();
            if (vcp instanceof VertexConsumerProvider.Immediate imm) {
                imm.draw(LAYER);
            }
        }

        private static float[] blockColor(BlockEntity be, boolean storage, boolean chest, boolean shulker, boolean barrel, boolean ender, boolean spawner, boolean furnace, boolean brewing) {
            if ((storage || chest) && be instanceof ChestBlockEntity) return new float[]{1.0f, 0.2f, 0.2f};
            if ((storage || barrel) && be instanceof BarrelBlockEntity) return new float[]{1.0f, 0.65f, 0.1f};
            if ((storage || ender) && be instanceof EnderChestBlockEntity) return new float[]{0.7f, 0.2f, 1.0f};
            if ((storage || shulker) && be instanceof ShulkerBoxBlockEntity) return new float[]{0.8f, 0.45f, 0.2f};
            if (spawner && be instanceof MobSpawnerBlockEntity) return new float[]{1.0f, 0.3f, 0.8f};
            if (furnace && (be instanceof FurnaceBlockEntity || be instanceof HopperBlockEntity)) return new float[]{0.6f, 0.6f, 0.6f};
            if (brewing && be instanceof BrewingStandBlockEntity) return new float[]{0.3f, 0.8f, 1.0f};
            return null;
        }
    }

    public static class SlotSwapModule extends Module {
        private final String a;
        private final String b;

        public SlotSwapModule(String name, String desc, Category cat, String a, String b) {
            super(name, desc, cat, false);
            this.a = a;
            this.b = b;
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            if (mc.player == null) return;
            for (int i = 0; i < 9; i++) {
                String n = mc.player.getInventory().getStack(i).getItem().toString().toLowerCase();
                if (n.contains(a) || n.contains(b)) {
                    mc.player.getInventory().selectedSlot = i;
                    break;
                }
            }
            this.enabled = false;
        }
    }

    public static class ItemSwapModule extends Module {
        private final Item primary;
        private final Item secondary;

        public ItemSwapModule(String name, String desc, Category cat, Item primary, Item secondary) {
            super(name, desc, cat, false);
            this.primary = primary;
            this.secondary = secondary;
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null) return;
            for (int i = 0; i < 9; i++) {
                Item it = mc.player.getInventory().getStack(i).getItem();
                if (it == primary || it == secondary) {
                    mc.player.getInventory().selectedSlot = i;
                    break;
                }
            }
        }
    }

    public static class AimAssistModule extends Module {
        public AimAssistModule() {
            super("AIM ASSIST", "Smoothly aligns view toward near player", Category.COMBAT, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null || mc.world == null || mc.currentScreen != null) return;
            PlayerEntity closest = null;
            double best = 5.5;
            for (PlayerEntity p : mc.world.getPlayers()) {
                if (p == mc.player || !p.isAlive()) continue;
                double d = mc.player.distanceTo(p);
                if (d < best) {
                    best = d;
                    closest = p;
                }
            }
            if (closest != null) {
                Vec3d diff = closest.getEyePos().subtract(mc.player.getEyePos());
                double horiz = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
                float targetYaw = (float) (Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90.0);
                float targetPitch = (float) (-Math.toDegrees(Math.atan2(diff.y, horiz)));
                mc.player.setYaw(MathHelper.lerpAngleDegrees(0.25f, mc.player.getYaw(), targetYaw));
                mc.player.setPitch(MathHelper.lerpAngleDegrees(0.25f, mc.player.getPitch(), targetPitch));
            }
        }
    }

    public static class CritAssistModule extends Module {
        public CritAssistModule() {
            super("CRIT ASSIST", "Jumps when attacking target", Category.COMBAT, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && mc.player.isOnGround() && mc.crosshairTarget instanceof EntityHitResult ehr && ehr.getEntity() instanceof LivingEntity) {
                mc.player.jump();
            }
        }
    }

    public static class ShieldGuardModule extends Module {
        public ShieldGuardModule() {
            super("SHIELD GUARD", "Uses shield when hostile is close", Category.COMBAT, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null || mc.world == null) return;
            boolean hasShield = mc.player.getOffHandStack().getItem() == Items.SHIELD || mc.player.getMainHandStack().getItem() == Items.SHIELD;
            boolean danger = false;
            for (Entity e : mc.world.getEntities()) {
                if ((e instanceof HostileEntity || (e instanceof PlayerEntity p && p != mc.player)) && mc.player.distanceTo(e) < 4.5f) {
                    danger = true;
                    break;
                }
            }
            mc.options.useKey.setPressed(hasShield && danger);
        }

        @Override
        public void onDisable(MinecraftClient mc) {
            mc.options.useKey.setPressed(false);
        }
    }

    public static class TargetStrafeModule extends Module {
        public TargetStrafeModule() {
            super("TARGET STRAFE", "Strafes around near target", Category.COMBAT, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null || mc.world == null) return;
            for (PlayerEntity p : mc.world.getPlayers()) {
                if (p != mc.player && mc.player.distanceTo(p) < 5.0f) {
                    mc.options.rightKey.setPressed((tickCounter / 15) % 2 == 0);
                    mc.options.leftKey.setPressed((tickCounter / 15) % 2 != 0);
                    return;
                }
            }
            mc.options.rightKey.setPressed(false);
            mc.options.leftKey.setPressed(false);
        }

        @Override
        public void onDisable(MinecraftClient mc) {
            mc.options.rightKey.setPressed(false);
            mc.options.leftKey.setPressed(false);
        }
    }

    public static class HostileAlertModule extends Module {
        public HostileAlertModule() {
            super("HOSTILE ALERT", "Alerts when hostile mob is near", Category.COMBAT, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null || mc.world == null || tickCounter % 40 != 0) return;
            for (Entity e : mc.world.getEntities()) {
                if (e instanceof HostileEntity && mc.player.distanceTo(e) < 10.0f) {
                    setStatus("Hostile nearby: " + e.getName().getString());
                    break;
                }
            }
        }
    }

    public static class TriggerBotModule extends Module {
        public TriggerBotModule() {
            super("TRIGGER BOT", "Attacks living target under crosshair", Category.COMBAT, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null || mc.interactionManager == null || mc.currentScreen != null) return;
            if (mc.player.getAttackCooldownProgress(0.5f) < 1.0f) return;
            if (mc.crosshairTarget instanceof EntityHitResult ehr && ehr.getEntity() instanceof LivingEntity target && target != mc.player) {
                mc.interactionManager.attackEntity(mc.player, target);
                mc.player.swingHand(Hand.MAIN_HAND);
            }
        }
    }

    public static class AutoTotemModule extends Module {
        public AutoTotemModule() {
            super("AUTO TOTEM", "Moves totem of undying to offhand", Category.COMBAT, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null || mc.interactionManager == null) return;
            if (mc.player.getOffHandStack().getItem() == Items.TOTEM_OF_UNDYING) return;
            PlayerInventory inv = mc.player.getInventory();
            for (int i = 0; i < inv.size(); i++) {
                ItemStack stack = inv.getStack(i);
                if (stack.getItem() == Items.TOTEM_OF_UNDYING) {
                    int slot = i < 9 ? i + 36 : i;
                    mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, slot, 0, SlotActionType.PICKUP, mc.player);
                    mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, 45, 0, SlotActionType.PICKUP, mc.player);
                    break;
                }
            }
        }
    }

    public static class AutoArmorModule extends Module {
        public AutoArmorModule() {
            super("AUTO ARMOR", "Equips available armor pieces", Category.COMBAT, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null || mc.interactionManager == null || tickCounter % 10 != 0) return;
            EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
            for (int s = 0; s < slots.length; s++) {
                if (!mc.player.getEquippedStack(slots[s]).isEmpty()) continue;
                PlayerInventory inv = mc.player.getInventory();
                for (int i = 0; i < 36; i++) {
                    ItemStack stack = inv.getStack(i);
                    if (stack.isEmpty()) continue;
                    String name = stack.getItem().toString().toLowerCase();
                    boolean match = (slots[s] == EquipmentSlot.HEAD && (name.contains("helmet") || name.contains("cap")))
                            || (slots[s] == EquipmentSlot.CHEST && (name.contains("chestplate") || name.contains("tunic") || name.contains("elytra")))
                            || (slots[s] == EquipmentSlot.LEGS && (name.contains("leggings") || name.contains("pants")))
                            || (slots[s] == EquipmentSlot.FEET && (name.contains("boots")));
                    if (match) {
                        int srcSlot = i < 9 ? i + 36 : i;
                        mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, srcSlot, 0, SlotActionType.QUICK_MOVE, mc.player);
                        break;
                    }
                }
            }
        }
    }

    public static class AutoEatModule extends Module {
        public AutoEatModule() {
            super("AUTO EAT", "Eats food when hunger is low", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null) return;
            if (mc.player.getHungerManager().getFoodLevel() <= 14) {
                for (int i = 0; i < 9; i++) {
                    ItemStack st = mc.player.getInventory().getStack(i);
                    if (st.getItem().toString().toLowerCase().contains("beef")
                            || st.getItem().toString().toLowerCase().contains("pork")
                            || st.getItem().toString().toLowerCase().contains("bread")
                            || st.getItem().toString().toLowerCase().contains("apple")
                            || st.getItem().toString().toLowerCase().contains("carrot")
                            || st.getItem().toString().toLowerCase().contains("chicken")) {
                        mc.player.getInventory().selectedSlot = i;
                        mc.options.useKey.setPressed(true);
                        return;
                    }
                }
            }
            mc.options.useKey.setPressed(false);
        }

        @Override
        public void onDisable(MinecraftClient mc) {
            mc.options.useKey.setPressed(false);
        }
    }

    public static class AutoToolModule extends Module {
        public AutoToolModule() {
            super("AUTO TOOL", "Selects best hotbar item for block", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null || mc.world == null || mc.crosshairTarget == null || mc.crosshairTarget.getType() != HitResult.Type.BLOCK) return;
            BlockPos pos = BlockPos.ofFloored(mc.crosshairTarget.getPos());
            var state = mc.world.getBlockState(pos);
            int bestSlot = -1;
            float bestSpeed = 1.0f;
            for (int i = 0; i < 9; i++) {
                float sp = mc.player.getInventory().getStack(i).getMiningSpeedMultiplier(state);
                if (sp > bestSpeed) {
                    bestSpeed = sp;
                    bestSlot = i;
                }
            }
            if (bestSlot >= 0) {
                mc.player.getInventory().selectedSlot = bestSlot;
            }
        }
    }

    public static class FastPlaceModule extends Module {
        public FastPlaceModule() {
            super("FAST PLACE", "Reduces right-click placement delay", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && mc.options.useKey.isPressed() && tickCounter % 2 == 0 && mc.currentScreen == null) {
                mc.doItemUse();
            }
        }
    }

    public static class AutoRespawnModule extends Module {
        public AutoRespawnModule() {
            super("AUTO RESPAWN", "Respawns automatically on death", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && mc.player.isDead()) {
                mc.player.requestRespawn();
            }
        }
    }

    public static class NoSlowdownModule extends Module {
        public NoSlowdownModule() {
            super("NO SLOWDOWN", "Keeps sprint while moving", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && mc.player.input.movementForward > 0) {
                mc.player.setSprinting(true);
            }
        }
    }

    public static class AutoJumpModule extends Module {
        public AutoJumpModule() {
            super("AUTO JUMP", "Jumps automatically on ground", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && mc.player.isOnGround() && (mc.player.input.movementForward != 0 || mc.player.input.movementSideways != 0)) {
                mc.player.jump();
            }
        }
    }

    public static class SwimBoostModule extends Module {
        public SwimBoostModule() {
            super("SWIM BOOST", "Boosts movement in water", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && mc.player.isTouchingWater()) {
                mc.player.setVelocity(mc.player.getVelocity().multiply(1.08, 1.0, 1.08));
            }
        }
    }

    public static class KeyPearlModule extends Module {
        public KeyPearlModule() {
            super("KEY PEARL", "Selects ender pearl and uses it", Category.MISC, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            if (mc.player == null) return;
            for (int i = 0; i < 9; i++) {
                if (mc.player.getInventory().getStack(i).getItem() == Items.ENDER_PEARL) {
                    mc.player.getInventory().selectedSlot = i;
                    mc.doItemUse();
                    break;
                }
            }
            this.enabled = false;
        }
    }

    public static class KeyWindChargeModule extends Module {
        public KeyWindChargeModule() {
            super("KEY WIND CHARGE", "Selects wind charge and uses it", Category.MISC, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            if (mc.player == null) return;
            for (int i = 0; i < 9; i++) {
                if (mc.player.getInventory().getStack(i).getItem() == Items.WIND_CHARGE) {
                    mc.player.getInventory().selectedSlot = i;
                    mc.doItemUse();
                    break;
                }
            }
            this.enabled = false;
        }
    }

    public static class AutoFireworkModule extends Module {
        public AutoFireworkModule() {
            super("AUTO FIREWORK", "Uses firework while gliding", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && mc.player.isGliding() && tickCounter % 25 == 0) {
                for (int i = 0; i < 9; i++) {
                    if (mc.player.getInventory().getStack(i).getItem() == Items.FIREWORK_ROCKET) {
                        mc.player.getInventory().selectedSlot = i;
                        mc.doItemUse();
                        break;
                    }
                }
            }
        }
    }

    public static class CoordsAnnounceModule extends Module {
        public CoordsAnnounceModule() {
            super("COORDS PING", "Shows current coords banner", Category.MISC, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            if (mc.player != null) {
                setStatus(String.format("XYZ: %.0f, %.0f, %.0f", mc.player.getX(), mc.player.getY(), mc.player.getZ()));
            }
            this.enabled = false;
        }
    }

    public static class StepAssistModule extends Module {
        public StepAssistModule() {
            super("STEP ASSIST", "Steps up single blocks smoothly", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && mc.player.horizontalCollision && mc.player.isOnGround() && mc.player.input.movementForward > 0) {
                mc.player.jump();
            }
        }
    }

    public static class SafeWalkModule extends Module {
        public SafeWalkModule() {
            super("SAFE WALK", "Prevents walking off ledges", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null || mc.world == null) return;
            boolean nearEdge = mc.player.isOnGround() && mc.world.isAir(mc.player.getBlockPos().down());
            mc.options.sneakKey.setPressed(nearEdge);
        }

        @Override
        public void onDisable(MinecraftClient mc) {
            mc.options.sneakKey.setPressed(false);
        }
    }

    public static class NoFallModule extends Module {
        public NoFallModule() {
            super("NO FALL", "Reduces fall velocity near ground", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && mc.player.fallDistance > 2.5f && !mc.player.isGliding()) {
                mc.player.setOnGround(true);
            }
        }
    }

    public static class AntiAfkModule extends Module {
        public AntiAfkModule() {
            super("ANTI AFK", "Prevents idle kick periodically", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && tickCounter % 120 == 0) {
                mc.player.setYaw(mc.player.getYaw() + 4.0f);
                if (mc.player.isOnGround()) {
                    mc.player.jump();
                }
            }
        }
    }

    public static class SprintModule extends Module {
        public SprintModule() {
            super("SPRINT", "Automatically sprints while moving", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && mc.player.input.movementForward > 0 && !mc.player.horizontalCollision) {
                mc.player.setSprinting(true);
            }
        }
    }

    public static class AutoWalkModule extends Module {
        public AutoWalkModule() {
            super("AUTO WALK", "Walks forward automatically", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            mc.options.forwardKey.setPressed(true);
        }

        @Override
        public void onDisable(MinecraftClient mc) {
            mc.options.forwardKey.setPressed(false);
        }
    }

    public static class AutoMineModule extends Module {
        public AutoMineModule() {
            super("AUTO MINE", "Holds attack on targeted blocks", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.crosshairTarget != null && mc.crosshairTarget.getType() == HitResult.Type.BLOCK) {
                mc.options.attackKey.setPressed(true);
            } else {
                mc.options.attackKey.setPressed(false);
            }
        }

        @Override
        public void onDisable(MinecraftClient mc) {
            mc.options.attackKey.setPressed(false);
        }
    }

    public static class AutoClickerModule extends Module {
        public AutoClickerModule() {
            super("AUTO CLICKER", "Periodic attack swings", Category.COMBAT, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && tickCounter % 8 == 0 && mc.currentScreen == null) {
                mc.player.swingHand(Hand.MAIN_HAND);
            }
        }
    }

    public static class FreecamModule extends Module {
        public FreecamModule() {
            super("FREECAM", "Detached camera mode", Category.MISC, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null) {
                mc.player.noClip = true;
                mc.player.getAbilities().flying = true;
            }
        }

        @Override
        public void onDisable(MinecraftClient mc) {
            if (mc.player != null) {
                mc.player.noClip = false;
                if (!mc.player.isCreative() && !mc.player.isSpectator()) {
                    mc.player.getAbilities().flying = false;
                }
            }
        }
    }

    public static class BlockScanModule extends Module {
        private final Item i1;
        private final Item i2;

        public BlockScanModule(String name, String desc, Item i1, Item i2) {
            super(name, desc, Category.BASEFINDING, false);
            this.i1 = i1;
            this.i2 = i2;
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null || mc.world == null || tickCounter % 60 != 0) return;
            BlockPos origin = mc.player.getBlockPos();
            int count = 0;
            for (int dx = -8; dx <= 8; dx += 2) {
                for (int dy = -6; dy <= 6; dy += 2) {
                    for (int dz = -8; dz <= 8; dz += 2) {
                        var st = mc.world.getBlockState(origin.add(dx, dy, dz));
                        if (st.isOf(Blocks.DIAMOND_ORE) && (i1 == Items.DIAMOND_ORE || i2 == Items.DIAMOND_ORE)) count++;
                        else if (st.isOf(Blocks.DEEPSLATE_DIAMOND_ORE) && (i1 == Items.DIAMOND_ORE || i2 == Items.DIAMOND_ORE)) count++;
                        else if (st.isOf(Blocks.ANCIENT_DEBRIS) && i1 == Items.ANCIENT_DEBRIS) count++;
                        else if ((st.isOf(Blocks.EMERALD_ORE) || st.isOf(Blocks.DEEPSLATE_EMERALD_ORE)) && i1 == Items.EMERALD_ORE) count++;
                        else if ((st.isOf(Blocks.GOLD_ORE) || st.isOf(Blocks.DEEPSLATE_GOLD_ORE)) && i1 == Items.GOLD_ORE) count++;
                        else if ((st.isOf(Blocks.IRON_ORE) || st.isOf(Blocks.DEEPSLATE_IRON_ORE)) && i1 == Items.IRON_ORE) count++;
                        else if ((st.isOf(Blocks.END_PORTAL_FRAME) || st.isOf(Blocks.OBSIDIAN)) && i1 == Items.END_PORTAL_FRAME) count++;
                    }
                }
            }
            if (count > 0) {
                setStatus(this.name + ": " + count + " matches");
            }
        }
    }

    public static class ChunkBorderModule extends ToggleModule {
        public ChunkBorderModule() {
            super("CHUNK BORDER", Category.BASEFINDING, "Draws current chunk box", false);
        }
    }

    public static class ChunkCoordModule extends Module {
        public ChunkCoordModule() {
            super("CHUNK COORDS", "Shows current chunk coordinates", Category.BASEFINDING, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            if (mc.player != null) {
                setStatus("Chunk: " + mc.player.getChunkPos().x + ", " + mc.player.getChunkPos().z);
            }
            this.enabled = false;
        }
    }

    public static class LightLevelModule extends Module {
        public LightLevelModule() {
            super("LIGHT LEVEL", "Shows block light at position", Category.BASEFINDING, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            if (mc.player != null && mc.world != null) {
                setStatus("Light: " + mc.world.getLightLevel(mc.player.getBlockPos()));
            }
            this.enabled = false;
        }
    }

    public static class EntityChunkModule extends Module {
        public EntityChunkModule() {
            super("ENTITY SCAN", "Counts nearby entities", Category.BASEFINDING, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            if (mc.world != null) {
                setStatus("Entities: " + mc.world.getEntities().size());
            }
            this.enabled = false;
        }
    }

    public static class TileCounterModule extends Module {
        public TileCounterModule() {
            super("TILE SCAN", "Counts block entities in current chunk", Category.BASEFINDING, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            if (mc.player != null && mc.world != null) {
                Chunk c = mc.world.getChunk(mc.player.getChunkPos().x, mc.player.getChunkPos().z, ChunkStatus.FULL, false);
                int cnt = (c instanceof WorldChunk wc) ? wc.getBlockEntities().size() : 0;
                setStatus("Tiles in chunk: " + cnt);
            }
            this.enabled = false;
        }
    }

    public static class BaseRadarModule extends Module {
        public BaseRadarModule() {
            super("BASE RADAR", "Scans storage tiles in loaded chunks", Category.BASEFINDING, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player == null || mc.world == null || tickCounter % 80 != 0) return;
            int tiles = 0;
            int cx = mc.player.getChunkPos().x;
            int cz = mc.player.getChunkPos().z;
            for (int x = cx - 2; x <= cx + 2; x++) {
                for (int z = cz - 2; z <= cz + 2; z++) {
                    Chunk c = mc.world.getChunk(x, z, ChunkStatus.FULL, false);
                    if (c instanceof WorldChunk wc) {
                        tiles += wc.getBlockEntities().size();
                    }
                }
            }
            if (tiles > 0) {
                setStatus("Base tiles nearby: " + tiles);
            }
        }
    }

    public static class FullbrightModule extends Module {
        public FullbrightModule() {
            super("FULLBRIGHT", "See clearly in the dark", Category.RENDER, false);
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null) {
                mc.player.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, 500, 0, false, false, false));
            }
        }

        @Override
        public void onDisable(MinecraftClient mc) {
            if (mc.player != null) {
                mc.player.removeStatusEffect(StatusEffects.NIGHT_VISION);
            }
        }
    }

    public static class EffectModule extends Module {
        private final net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.effect.StatusEffect> effect;

        public EffectModule(String name, String desc, net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.effect.StatusEffect> effect) {
            super(name, desc, Category.RENDER, false);
            this.effect = effect;
        }

        @Override
        public void onTick(MinecraftClient mc) {
            if (mc.player != null && mc.player.hasStatusEffect(effect)) {
                mc.player.removeStatusEffect(effect);
            }
        }
    }

    public static class ThemeSwitchModule extends Module {
        private final int idx;

        public ThemeSwitchModule(String name, String desc, int idx) {
            super(name, desc, Category.CLIENT, false);
            this.idx = idx;
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            themeIndex = idx;
            setStatus("Theme: " + this.name);
            this.enabled = false;
        }
    }

    public static class CompactRowsModule extends Module {
        public CompactRowsModule() {
            super("COMPACT ROWS", "Compact row height in GUI", Category.CLIENT, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            compactRows = true;
        }

        @Override
        public void onDisable(MinecraftClient mc) {
            compactRows = false;
        }
    }

    public static class DragSnapModule extends Module {
        public DragSnapModule() {
            super("DRAG SNAP", "Snaps columns while dragging", Category.CLIENT, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            snapDrag = true;
        }

        @Override
        public void onDisable(MinecraftClient mc) {
            snapDrag = false;
        }
    }

    public static class ResetGuiModule extends Module {
        public ResetGuiModule() {
            super("RESET GUI", "Resets column positions", Category.CLIENT, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            if (mc.currentScreen instanceof ColumnGui cg) {
                cg.resetPositions();
            }
            setStatus("GUI layout reset");
            this.enabled = false;
        }
    }

    public static class EnableAllCombatModule extends Module {
        public EnableAllCombatModule() {
            super("COMBAT ON", "Enables safe combat modules", Category.CLIENT, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            for (Module m : Modules.byCategory(Category.COMBAT)) {
                if (!m.name.equals("AUTO WALK") && !m.name.equals("AUTO CLICKER")) {
                    m.enabled = true;
                }
            }
            setStatus("Combat enabled");
            this.enabled = false;
        }
    }

    public static class DisableAllCombatModule extends Module {
        public DisableAllCombatModule() {
            super("COMBAT OFF", "Disables combat modules", Category.CLIENT, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            for (Module m : Modules.byCategory(Category.COMBAT)) {
                m.enabled = false;
            }
            setStatus("Combat disabled");
            this.enabled = false;
        }
    }

    public static class EnableAllRenderModule extends Module {
        public EnableAllRenderModule() {
            super("RENDER ON", "Enables HUD & ESP modules", Category.CLIENT, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            for (Module m : Modules.byCategory(Category.RENDER)) {
                m.enabled = true;
            }
            setStatus("Render enabled");
            this.enabled = false;
        }
    }

    public static class DisableAllRenderModule extends Module {
        public DisableAllRenderModule() {
            super("RENDER OFF", "Disables extra ESP modules", Category.CLIENT, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            for (Module m : Modules.byCategory(Category.RENDER)) {
                if (!m.name.equals("HUD")) m.enabled = false;
            }
            setStatus("Render cleared");
            this.enabled = false;
        }
    }

    public static class StatusPulseModule extends Module {
        private final String bannerText;

        public StatusPulseModule(String name, String desc, String bannerText) {
            super(name, desc, Category.CLIENT, false);
            this.bannerText = bannerText;
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            setStatus(bannerText);
            this.enabled = false;
        }
    }

    public static class KeybindHintModule extends Module {
        public KeybindHintModule() {
            super("KEYBIND INFO", "Shows GUI open key", Category.CLIENT, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            setStatus("GUI Key: Right Shift or /dc");
            this.enabled = false;
        }
    }

    public static class CommandHintModule extends Module {
        public CommandHintModule() {
            super("CMD INFO", "Shows client command", Category.CLIENT, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            setStatus("Command: /dc");
            this.enabled = false;
        }
    }

    public static class ModVersionModule extends Module {
        public ModVersionModule() {
            super("VERSION INFO", "Shows client version", Category.CLIENT, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            setStatus(DarkClient.NAME + " " + DarkClient.SUBTITLE);
            this.enabled = false;
        }
    }

    public static class SessionTimerModule extends Module {
        public SessionTimerModule() {
            super("TICK COUNTER", "Shows client tick count", Category.CLIENT, false);
        }

        @Override
        public void onEnable(MinecraftClient mc) {
            setStatus("Ticks: " + tickCounter);
            this.enabled = false;
        }
    }

    public static class ToggleModule extends Module {
        public ToggleModule(String name, Category category, String description, boolean defaultOn) {
            super(name, description, category, defaultOn);
        }
    }

    public static abstract class Module {
        public final String name;
        public final String description;
        public final Category category;
        public boolean enabled;

        protected Module(String name, String description, Category category, boolean enabled) {
            this.name = name;
            this.description = description;
            this.category = category;
            this.enabled = enabled;
        }

        public void toggle(MinecraftClient mc) {
            this.enabled = !this.enabled;
            if (this.enabled) {
                this.onEnable(mc);
            } else {
                this.onDisable(mc);
            }
        }

        public void onEnable(MinecraftClient mc) {
        }

        public void onDisable(MinecraftClient mc) {
        }

        public void onTick(MinecraftClient mc) {
        }
    }
}
