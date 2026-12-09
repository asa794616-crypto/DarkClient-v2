package com.darkclient;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.class_10799;
import net.minecraft.class_1293;
import net.minecraft.class_1294;
import net.minecraft.class_1297;
import net.minecraft.class_1657;
import net.minecraft.class_1921;
import net.minecraft.class_1921.class_4688;
import net.minecraft.class_2246;
import net.minecraft.class_2248;
import net.minecraft.class_238;
import net.minecraft.class_243;
import net.minecraft.class_2561;
import net.minecraft.class_2586;
import net.minecraft.class_2595;
import net.minecraft.class_2601;
import net.minecraft.class_2611;
import net.minecraft.class_2614;
import net.minecraft.class_2627;
import net.minecraft.class_2646;
import net.minecraft.class_2806;
import net.minecraft.class_2818;
import net.minecraft.class_304;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_3675;
import net.minecraft.class_3719;
import net.minecraft.class_3866;
import net.minecraft.class_437;
import net.minecraft.class_4587;
import net.minecraft.class_4588;
import net.minecraft.class_4597;
import net.minecraft.class_4668;
import net.minecraft.class_9779;
import net.minecraft.class_9974;

public class DarkClient
implements ClientModInitializer {
    public static final String NAME = "DarkClient";
    private static class_304 guiKey;
    private static boolean openGui;

    public void onInitializeClient() {
        Modules.init();
        guiKey = KeyBindingHelper.registerKeyBinding((class_304)new class_304("key.darkclient.gui", class_3675.class_307.field_1668, 344, "category.darkclient"));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register((LiteralArgumentBuilder)ClientCommandManager.literal((String)"dc").executes(ctx -> {
            openGui = true;
            return 1;
        })));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean pressed = false;
            while (guiKey.method_1436()) {
                pressed = true;
            }
            if ((pressed || openGui) && mc.field_1755 == null) {
                mc.method_1507((class_437)new ClickGui());
            }
            if (openGui && mc.field_1755 != null) {
                openGui = false;
            }
            if (mc.field_1724 != null && mc.field_1687 != null) {
                Modules.tick();
            }
        });
        WorldRenderEvents.LAST.register(Render::onWorldRender);
        HudRenderCallback.EVENT.register(Hud::render);
    }

    public static class Modules {
        public static final List<Module> list = new ArrayList<Module>();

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
                return (T)m;
            }
            return null;
        }
    }

    public static class ClickGui
    extends class_437 {
        private static final int W = 190;
        private static final int ROW_H = 26;
        private static final int HEAD_H = 34;
        private int x = 30;
        private int y = 30;
        private boolean dragging;
        private double dx;
        private double dy;

        public ClickGui() {
            super((class_2561)class_2561.method_43470((String)DarkClient.NAME));
        }

        public void method_25394(class_332 g, int mx, int my, float delta) {
            // Full black background
            g.method_25294(0, 0, this.field_22789, this.field_22790, 0xFF000000);
            // Draw random stars
            java.util.Random rand = new java.util.Random(42);
            for (int i = 0; i < 80; i++) {
                int sx = rand.nextInt(this.field_22789);
                int sy = rand.nextInt(this.field_22790);
                int size = rand.nextBoolean() ? 1 : 2;
                g.method_25294(sx, sy, sx + size, sy + size, 0xFFFFFFFF);
            }
            int h = 34 + 26 * Modules.list.size() + 6;
            g.method_25294(this.x - 1, this.y - 1, this.x + 190 + 1, this.y + h + 1, -2501437);
            g.method_25294(this.x, this.y, this.x + 190, this.y + h, 0xCC0A0A0A);
            g.method_25294(this.x, this.y, this.x + 190, this.y + 34, 0xFF1A0000);
            g.method_25294(this.x, this.y + 34, this.x + 190, this.y + 34 + 1, -2501437);
            Skull.draw(g, this.x + 4, this.y + 4, 3);
            g.method_25303(this.field_22793, DarkClient.NAME.toUpperCase(), this.x + 34, this.y + 9, -2501437);
            g.method_25303(this.field_22793, "bones & shadows", this.x + 34, this.y + 20, -9474973);
            int ry = this.y + 34 + 4;
            String hover = null;
            for (Module m : Modules.list) {
                boolean over = mx >= this.x && mx <= this.x + 190 && my >= ry && my < ry + 26;
                g.method_25294(this.x + 3, ry, this.x + 190 - 3, ry + 26 - 2, m.enabled ? 0xFF3A0000 : 0xFF111111);
                if (m.enabled) {
                    g.method_25294(this.x + 3, ry, this.x + 6, ry + 26 - 2, -2501437);
                } else if (over) {
                    g.method_25294(this.x + 3, ry, this.x + 5, ry + 26 - 2, -3139544);
                }
                g.method_25303(this.field_22793, m.name, this.x + 14, ry + 8, m.enabled ? -1646128 : -9474973);
                g.method_25303(this.field_22793, m.enabled ? "ON" : "OFF", this.x + 190 - 30, ry + 8, m.enabled ? -3139544 : -9474973);
                if (over) {
                    hover = m.description;
                }
                ry += 26;
            }
            if (hover != null) {
                int tw = this.field_22793.method_1727(hover);
                g.method_25294(mx + 6, my + 6, mx + tw + 16, my + 20, 0xCC0A0A0A);
                g.method_25303(this.field_22793, hover, mx + 11, my + 9, -1646128);
            }
        }

        public boolean method_25402(double mx, double my, int button) {
            if (mx >= (double)this.x && mx <= (double)(this.x + 190) && my >= (double)this.y && my <= (double)(this.y + 34)) {
                this.dragging = true;
                this.dx = mx - (double)this.x;
                this.dy = my - (double)this.y;
                return true;
            }
            int ry = this.y + 34 + 4;
            for (Module m : Modules.list) {
                if (mx >= (double)this.x && mx <= (double)(this.x + 190) && my >= (double)ry && my < (double)(ry + 26)) {
                    m.toggle();
                    return true;
                }
                ry += 26;
            }
            return super.method_25402(mx, my, button);
        }

        public boolean method_25403(double mx, double my, int b, double ddx, double ddy) {
            if (this.dragging) {
                this.x = (int)(mx - this.dx);
                this.y = (int)(my - this.dy);
                return true;
            }
            return super.method_25403(mx, my, b, ddx, ddy);
        }

        public boolean method_25406(double mx, double my, int b) {
            this.dragging = false;
            return super.method_25406(mx, my, b);
        }

        public boolean method_25421() {
            return false;
        }
    }

    public static class Hud {
        public static void render(class_332 g, class_9779 tick) {
            class_310 mc = class_310.method_1551();
            if (mc.field_1724 == null || mc.field_1690.field_1842) {
                return;
            }
            class_327 tr = mc.field_1772;
            String title = "DarkClient  " + mc.method_47599() + " fps";
            int tw = tr.method_1727(title);
            g.method_25294(4, 4, 30 + tw + 8, 24, -871954680);
            g.method_25294(4, 23, 30 + tw + 8, 24, -2501437);
            Skull.draw(g, 8, 8, 2);
            g.method_25303(tr, title, 30, 11, -1646128);
            int y = 4;
            int sw = mc.method_22683().method_4486();
            for (Module m : Modules.list) {
                if (!m.enabled) continue;
                int w = tr.method_1727(m.name);
                g.method_25294(sw - w - 12, y, sw - 2, y + 12, -871954680);
                g.method_25294(sw - 4, y, sw - 2, y + 12, -2501437);
                g.method_25303(tr, m.name, sw - w - 8, y + 2, -1646128);
                y += 13;
            }
        }
    }

    public static class Skull {
        private static final String[] PIXELS = new String[]{"..XXXX..", ".XXXXXX.", "XXXXXXXX", "XooXXooX", "XooXXooX", "XXXXXXXX", ".X.XX.X.", "..XXXX.."};

        public static void draw(class_332 g, int x, int y, int s) {
            for (int r = 0; r < PIXELS.length; ++r) {
                for (int c = 0; c < PIXELS[r].length(); ++c) {
                    char ch = PIXELS[r].charAt(c);
                    if (ch == '.') continue;
                    g.method_25294(x + c * s, y + r * s, x + (c + 1) * s, y + (r + 1) * s, ch == 'o' ? -3139544 : -2501437);
                }
            }
        }
    }

    public static class Theme {
        public static final int BG = 0xCC0A0A0A;
        public static final int HEADER = 0xFF1A0000;
        public static final int ROW = 0xFF111111;
        public static final int ROW_ON = 0xFF3A0000;
        public static final int BONE = -2501437;
        public static final int ACCENT = -3139544;
        public static final int TEXT = -1646128;
        public static final int MUTED = -9474973;
    }

    public static class Render {
        private static final RenderPipeline PIPE = RenderPipeline.builder((RenderPipeline.Snippet[])new RenderPipeline.Snippet[]{class_10799.field_56859}).withLocation("darkclient/lines").withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).build();
        private static final class_1921 LAYER = class_1921.method_24049((String)"darkclient_lines", (int)1536, (boolean)false, (boolean)false, (RenderPipeline)PIPE, (class_4688)class_4688.method_23598().method_23609(new class_4668.class_4677(OptionalDouble.of(2.0))).method_23617(false));

        public static void onWorldRender(WorldRenderContext ctx) {
            class_310 mc = class_310.method_1551();
            if (mc.field_1687 == null || mc.field_1724 == null) {
                return;
            }
            StorageEsp storage = Modules.get(StorageEsp.class);
            PlayerEsp esp = Modules.get(PlayerEsp.class);
            Tracers tracers = Modules.get(Tracers.class);
            if (!(storage.enabled || esp.enabled || tracers.enabled)) {
                return;
            }
            class_4587 m = ctx.matrixStack();
            class_4597 vcp = ctx.consumers();
            if (m == null || vcp == null) {
                return;
            }
            class_243 cam = ctx.camera().method_19326();
            m.method_22903();
            m.method_22904(-cam.field_1352, -cam.field_1351, -cam.field_1350);
            class_4588 vc = vcp.getBuffer(LAYER);
            if (storage.enabled) {
                int r = (Integer)mc.field_1690.method_42503().method_41753();
                int cx = mc.field_1724.method_31476().field_9181;
                int cz = mc.field_1724.method_31476().field_9180;
                for (int x = cx - r; x <= cx + r; ++x) {
                    for (int z = cz - r; z <= cz + r; ++z) {
                        class_2818 c = mc.field_1687.method_2935().method_2857(x, z, class_2806.field_12803, false);
                        if (!(c instanceof class_2818)) continue;
                        class_2818 wc = c;
                        for (class_2586 be : wc.method_12214().values()) {
                            float[] col = Render.storageColor(be);
                            if (col == null) continue;
                            class_9974.method_62295((class_4587)m, (class_4588)vc, (class_238)new class_238(be.method_11016()), (float)col[0], (float)col[1], (float)col[2], (float)1.0f);
                        }
                    }
                }
            }
            for (class_1297 e : mc.field_1687.method_18112()) {
                class_1657 p;
                if (!(e instanceof class_1657) || (p = (class_1657)e) == mc.field_1724) continue;
                if (esp.enabled) {
                    class_9974.method_62295((class_4587)m, (class_4588)vc, (class_238)p.method_5829(), (float)1.0f, (float)0.1f, (float)0.15f, (float)1.0f);
                }
                if (!tracers.enabled) continue;
                class_243 s = cam.method_1019(mc.field_1724.method_5828(1.0f));
                class_243 t = p.method_19538().method_1031(0.0, (double)(p.method_17682() / 2.0f), 0.0);
                class_243 d = t.method_1020(s).method_1029();
                class_4587.class_4665 en = m.method_23760();
                vc.method_56824(en, (float)s.field_1352, (float)s.field_1351, (float)s.field_1350).method_1336(255, 30, 40, 255).method_60831(en, (float)d.field_1352, (float)d.field_1351, (float)d.field_1350);
                vc.method_56824(en, (float)t.field_1352, (float)t.field_1351, (float)t.field_1350).method_1336(255, 30, 40, 255).method_60831(en, (float)d.field_1352, (float)d.field_1351, (float)d.field_1350);
            }
            m.method_22909();
            if (vcp instanceof class_4597.class_4598) {
                class_4597.class_4598 imm = (class_4597.class_4598)vcp;
                imm.method_22994(LAYER);
            }
        }

        private static float[] storageColor(class_2586 be) {
            if (be instanceof class_2646) {
                return new float[]{1.0f, 0.15f, 0.15f};
            }
            if (be instanceof class_2595) {
                return new float[]{1.0f, 0.6f, 0.1f};
            }
            if (be instanceof class_2611) {
                return new float[]{0.7f, 0.2f, 1.0f};
            }
            if (be instanceof class_3719) {
                return new float[]{0.7f, 0.45f, 0.2f};
            }
            if (be instanceof class_2627) {
                return new float[]{1.0f, 0.4f, 0.8f};
            }
            if (be instanceof class_2614 || be instanceof class_2601 || be instanceof class_3866) {
                return new float[]{0.6f, 0.6f, 0.6f};
            }
            return null;
        }
    }

    public static class Xray
    extends Module {
        public final Set<class_2248> blocks = Set.of(class_2246.field_10442, class_2246.field_29029, class_2246.field_10571, class_2246.field_29026, class_2246.field_23077, class_2246.field_10212, class_2246.field_29027, class_2246.field_10013, class_2246.field_29220, class_2246.field_10418, class_2246.field_29219, class_2246.field_10080, class_2246.field_29030, class_2246.field_10090, class_2246.field_29028, class_2246.field_27120, class_2246.field_29221, class_2246.field_10213, class_2246.field_22109, class_2246.field_10164, class_2246.field_10034, class_2246.field_10260);

        public Xray() {
            super("Xray", "Show only ores");
        }

        @Override
        public void onEnable() {
            if (Xray.mc.field_1769 != null) {
                Xray.mc.field_1769.method_3279();
            }
        }

        @Override
        public void onDisable() {
            if (Xray.mc.field_1769 != null) {
                Xray.mc.field_1769.method_3279();
            }
        }
    }

    public static class Fullbright
    extends Module {
        public Fullbright() {
            super("Fullbright", "See in the dark");
        }

        @Override
        public void onTick() {
            if (Fullbright.mc.field_1724 == null) {
                return;
            }
            Fullbright.mc.field_1724.method_6092(new class_1293(class_1294.field_5925, 500, 0, false, false, false));
        }

        @Override
        public void onDisable() {
            if (Fullbright.mc.field_1724 != null) {
                Fullbright.mc.field_1724.method_6016(class_1294.field_5925);
            }
        }
    }

    public static class Tracers
    extends Module {
        public Tracers() {
            super("Tracers", "Lines pointing to players");
        }
    }

    public static class PlayerEsp
    extends Module {
        public PlayerEsp() {
            super("Player ESP", "Boxes around players through walls");
        }
    }

    public static class StorageEsp
    extends Module {
        public StorageEsp() {
            super("Storage ESP", "Chests, barrels, shulkers through walls");
        }
    }

    public static abstract class Module {
        protected static final class_310 mc = class_310.method_1551();
        public final String name;
        public final String description;
        public boolean enabled;

        protected Module(String name, String description) {
            this.name = name;
            this.description = description;
        }

        public void toggle() {
            boolean bl = this.enabled = !this.enabled;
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
