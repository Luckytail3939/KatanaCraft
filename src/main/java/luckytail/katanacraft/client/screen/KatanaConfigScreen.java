package luckytail.katanacraft.client.screen;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import luckytail.katanacraft.ClientConfig;
import luckytail.katanacraft.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * KatanaCraft の設定画面（「Mods」→ KatanaCraft →「設定」）。
 * コンフィグ（common / client）の項目を一覧にして、その場で変えられる。
 * 「完了」で書き込み、「キャンセル」で捨てる。項目にカーソルを合わせると説明が出る。
 */
public class KatanaConfigScreen extends Screen {
    private final Screen parent;
    private ConfigList list;
    /** 変えた値（完了で書き込む） */
    private final List<Runnable> apply = new ArrayList<>();
    private final List<Supplier<Boolean>> valid = new ArrayList<>();
    private final List<Runnable> resets = new ArrayList<>();
    private Button done;

    public KatanaConfigScreen(Screen parent) {
        super(Component.translatable("config.katanacraft.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        apply.clear();
        valid.clear();
        resets.clear();
        list = new ConfigList(minecraft, width, height, 32, height - 36, 24);
        addSection(Component.translatable("config.katanacraft.section.client"), ClientConfig.SPEC, "client");
        addSection(Component.translatable("config.katanacraft.section.common"), Config.SPEC, "common");
        addWidget(list);
        done = addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> {
            if (!allValid()) return;
            apply.forEach(Runnable::run);
            save(Config.SPEC);
            save(ClientConfig.SPEC);
            onClose();
        }).bounds(width / 2 - 154, height - 28, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("config.katanacraft.reset"), b -> resets.forEach(Runnable::run))
                .bounds(width / 2 - 50, height - 28, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(width / 2 + 54, height - 28, 100, 20).build());
    }

    private static void save(ForgeConfigSpec spec) {
        try {
            spec.save();
        } catch (Exception ignored) {
            // まだ読み込まれていない（タイトル画面で common を開いた時など）
        }
    }

    private boolean allValid() {
        for (Supplier<Boolean> v : valid) if (!v.get()) return false;
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (done != null) done.active = allValid();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        list.render(g, mx, my, pt);
        g.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        g.drawCenteredString(font, Component.translatable("config.katanacraft.hint").withStyle(ChatFormatting.GRAY), width / 2, 20, 0xAAAAAA);
        super.render(g, mx, my, pt);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    // ------------------------------------------------------------------ 項目を並べる

    private void addSection(Component name, ForgeConfigSpec spec, String key) {
        list.add(new Header(name.copy().withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)));
        try {
            walk(spec, spec.getValues(), new ArrayList<>(), key);
        } catch (Exception e) {
            list.add(new Header(Component.translatable("config.katanacraft.unloaded").withStyle(ChatFormatting.GRAY)));
        }
    }

    private void walk(ForgeConfigSpec spec, UnmodifiableConfig cfg, List<String> path, String key) {
        for (Map.Entry<String, Object> en : cfg.valueMap().entrySet()) {
            List<String> p = new ArrayList<>(path);
            p.add(en.getKey());
            Object v = en.getValue();
            if (v instanceof UnmodifiableConfig sub) {
                list.add(new Header(label(String.join(".", p), en.getKey()).copy().withStyle(ChatFormatting.YELLOW)));
                walk(spec, sub, p, key);
            } else if (v instanceof ForgeConfigSpec.ConfigValue<?> cv) {
                ForgeConfigSpec.ValueSpec vs = spec.getRaw(p);
                addValue(String.join(".", p), cv, vs);
            }
        }
    }

    private Component label(String path, String fallback) {
        String k = "config.katanacraft." + path;
        return I18n.exists(k) ? Component.translatable(k) : Component.literal(fallback);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void addValue(String path, ForgeConfigSpec.ConfigValue<?> cv, ForgeConfigSpec.ValueSpec vs) {
        Component name = label(path, path.substring(path.lastIndexOf('.') + 1));
        String comment = vs != null && vs.getComment() != null ? vs.getComment() : "";
        Tooltip tip = Tooltip.create(Component.literal(comment));
        Object cur = cv.get();
        Object def = vs != null ? vs.getDefault() : cur;
        AbstractWidget w;
        int ww = 120;
        if (cur instanceof Boolean b) {
            CycleButton<Boolean> btn = CycleButton.onOffBuilder(b).displayOnlyValue().create(0, 0, ww, 20, name);
            apply.add(() -> ((ForgeConfigSpec.ConfigValue<Boolean>) cv).set(btn.getValue()));
            resets.add(() -> btn.setValue((Boolean) def));
            w = btn;
        } else if (cur instanceof Enum<?> en) {
            Enum<?>[] all = en.getDeclaringClass().getEnumConstants();
            CycleButton<Enum<?>> btn = CycleButton.<Enum<?>>builder(e -> {
                        String k = "config.katanacraft.enum." + e.name().toLowerCase(java.util.Locale.ROOT);
                        return I18n.exists(k) ? Component.translatable(k) : Component.literal(e.name());
                    })
                    .withValues(Arrays.asList(all)).withInitialValue(en).displayOnlyValue().create(0, 0, ww, 20, name);
            apply.add(() -> ((ForgeConfigSpec.ConfigValue) cv).set(btn.getValue()));
            resets.add(() -> btn.setValue((Enum<?>) def));
            w = btn;
        } else if (cur instanceof List<?> l) {
            EditBox box = new EditBox(font, 0, 0, ww, 18, name);
            box.setMaxLength(4096);
            box.setValue(String.join(", ", l.stream().map(String::valueOf).toList()));
            Supplier<List<String>> parse = () -> Arrays.stream(box.getValue().split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList();
            valid.add(() -> vs == null || vs.test(parse.get()));
            box.setResponder(s -> box.setTextColor(vs == null || vs.test(parse.get()) ? 0xE0E0E0 : 0xFF5555));
            apply.add(() -> ((ForgeConfigSpec.ConfigValue) cv).set(parse.get()));
            resets.add(() -> box.setValue(String.join(", ", ((List<?>) def).stream().map(String::valueOf).toList())));
            w = box;
        } else {
            // 数値・文字列
            EditBox box = new EditBox(font, 0, 0, ww, 18, name);
            box.setMaxLength(256);
            box.setValue(String.valueOf(cur));
            Supplier<Object> parse = () -> {
                String s = box.getValue().trim();
                try {
                    if (cur instanceof Integer) return Integer.parseInt(s);
                    if (cur instanceof Long) return Long.parseLong(s);
                    if (cur instanceof Double) return Double.parseDouble(s);
                    return s;
                } catch (NumberFormatException e) {
                    return null;
                }
            };
            Supplier<Boolean> ok = () -> {
                Object o = parse.get();
                return o != null && (vs == null || vs.test(o));
            };
            valid.add(ok);
            box.setResponder(s -> box.setTextColor(ok.get() ? 0xE0E0E0 : 0xFF5555));
            apply.add(() -> {
                Object o = parse.get();
                if (o != null) ((ForgeConfigSpec.ConfigValue) cv).set(o);
            });
            resets.add(() -> box.setValue(String.valueOf(def)));
            String range = vs != null && vs.getRange() != null ? "\n" + vs.getRange() : "";
            tip = Tooltip.create(Component.literal(comment + range));
            w = box;
        }
        w.setTooltip(tip);
        list.add(new Row(name, w));
    }

    // ------------------------------------------------------------------ 一覧

    private class ConfigList extends ContainerObjectSelectionList<CEntry> {
        ConfigList(Minecraft mc, int w, int h, int top, int bottom, int itemH) {
            super(mc, w, h, top, bottom, itemH);
        }

        void add(CEntry e) {
            addEntry(e);
        }

        @Override
        public int getRowWidth() {
            return Math.min(400, width - 40);
        }

        @Override
        protected int getScrollbarPosition() {
            return width / 2 + getRowWidth() / 2 + 6;
        }
    }

    private abstract static class CEntry extends ContainerObjectSelectionList.Entry<CEntry> {
    }

    private class Header extends CEntry {
        private final Component text;

        Header(Component text) {
            this.text = text;
        }

        @Override
        public void render(GuiGraphics g, int idx, int top, int left, int w, int h, int mx, int my, boolean hov, float pt) {
            g.drawString(font, text, left, top + 8, 0xFFFFFF);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of();
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of();
        }
    }

    private class Row extends CEntry {
        private final Component name;
        private final AbstractWidget widget;

        Row(Component name, AbstractWidget widget) {
            this.name = name;
            this.widget = widget;
        }

        @Override
        public void render(GuiGraphics g, int idx, int top, int left, int w, int h, int mx, int my, boolean hov, float pt) {
            g.drawString(font, name, left + 8, top + 6, 0xDDDDDD);
            widget.setX(left + w - widget.getWidth());
            widget.setY(top + (widget instanceof EditBox ? 1 : 0));
            widget.render(g, mx, my, pt);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(widget);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(widget);
        }
    }
}
