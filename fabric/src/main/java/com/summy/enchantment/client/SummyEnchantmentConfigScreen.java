package com.summy.enchantment.client;

import com.summy.enchantment.config.ArrowParticleStyle;
import com.summy.enchantment.config.ConfigLayout;
import com.summy.enchantment.config.ConfigLayout.Group;
import com.summy.enchantment.config.ConfigLayout.Section;
import com.summy.enchantment.config.DodgeSoundStyle;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.config.SummyEnchantmentConfig.Option;
import com.summy.enchantment.network.ConfigSync;
import com.summy.enchantment.particle.MeleeParticleLevels;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** SE 原生配置页。编辑值在应用前只保留在当前页面。 */
@Environment(EnvType.CLIENT)
public final class SummyEnchantmentConfigScreen extends Screen {
	private static final int BACKGROUND = 0xFF17151C;
	private static final int PANEL = 0xFF221E29;
	private static final int ROW = 0xFF2C2434;
	private static final int EDGE = 0xFF88748F;
	private static final int TEXT = 0xFFF4EDF7;
	private static final int MUTED = 0xFFBDB1C7;
	private static final int SELECTED = 0xFF49304E;
	private static final int FOCUS = 0xFFE7A2CD;
	private static final int AMBER = 0xFFF1C378;
	private static final int ERROR = 0xFFFFAAAC;
	private static final int MARGIN = 8;
	private static final int CONTROL_HEIGHT = 20;
	private static final String PREFIX = "text.summy_enchantment.config.";

	private final Screen parent;
	private final Map<Option, Draft> drafts = new EnumMap<>(Option.class);
	private final List<ClickableWidget> content = new ArrayList<>();
	private final List<SettingRow> rows = new ArrayList<>();
	private Section section = Section.GENERAL;
	private Group group;
	private Option selected;
	private String query = "";
	private Text notice;
	private boolean saveFailed;
	private boolean saving;
	private boolean narrow;
	private boolean drawer;
	private int panelX;
	private int panelWidth;
	private int first;
	private int visible;
	private int total;
	private int listTop;
	private int rowHeight;
	private int listBottom;
	private TextFieldWidget search;
	private ThemedButton apply;
	private ThemedButton discard;
	private ThemedButton resetAll;

	public SummyEnchantmentConfigScreen(Screen parent) {
		super(tr("title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		narrow = width < 500;
		if (!narrow) drawer = false;
		int clearWidth = Math.max(48, textRenderer.getWidth(tr("clear")) + 10);
		search = new TextFieldWidget(textRenderer, MARGIN, 25, width - 2 * MARGIN - clearWidth - 5,
				CONTROL_HEIGHT, tr("search"));
		search.setMaxLength(96);
		search.setText(query);
		search.setPlaceholder(tr("search"));
		addDrawableChild(search);
		search.setChangedListener(this::searchChanged);
		addDrawableChild(button(width - MARGIN - clearWidth, 25, clearWidth, tr("clear"),
				b -> search.setText(""), false));
		boolean wrapFooter = width < 360;
		int footerY = height - 26;
		int upperY = wrapFooter ? footerY - 23 : footerY;
		int footerWidth = Math.min(126, (width - 2 * MARGIN - 12) / (wrapFooter ? 2 : 4));
		listBottom = upperY - 18;
		addDrawableChild(button(MARGIN, upperY, footerWidth, tr("back"), b -> close(), false));
		resetAll = addDrawableChild(button(MARGIN + footerWidth + 4, upperY, footerWidth,
				tr("reset_all"), b -> confirmReset(), false));
		discard = addDrawableChild(button(width - MARGIN - 2 * footerWidth - 4, footerY, footerWidth,
				tr("discard"), b -> discardDrafts(), false));
		apply = addDrawableChild(button(width - MARGIN - footerWidth, footerY, footerWidth,
				tr("apply"), b -> applyDrafts(), false));
		apply.primary = true;
		content.clear();
		rebuildContent();
	}

	private void rebuildContent() {
		for (ClickableWidget widget : content) {
			if (getFocused() == widget) setFocused(null);
			remove(widget);
		}
		content.clear();
		rows.clear();
		panelX = narrow ? MARGIN : 160;
		panelWidth = width - panelX - MARGIN;
		listTop = 77;
		rowHeight = panelWidth < 340 && group != null && !searching() ? 43 : 26;
		visible = Math.max(1, (listBottom - listTop) / rowHeight);
		total = 0;
		if (!narrow) addSections(MARGIN, 51, 144, false);
		if (narrow) {
			addContent(button(panelX, 51, 76, tr("categories"), b -> {
				drawer = !drawer;
				first = 0;
				rebuildContent();
			}, false));
		}
		if (narrow && drawer) {
			addSections(panelX, listTop, panelWidth, true);
		} else if (searching()) {
			addSearchResults();
		} else if (group == null) {
			List<Group> groups = Arrays.stream(Group.values()).filter(item -> item.section() == section).toList();
			limitScroll(groups.size());
			for (int i = first; i < Math.min(total, first + visible); i++) {
				Group item = groups.get(i);
				addContent(button(panelX + 5, rowY(i), panelWidth - 15, groupLabel(item),
						b -> openGroup(item, null), true));
			}
		} else {
			int upWidth = Math.max(64, textRenderer.getWidth(tr("up")) + 12);
			addContent(button(width - MARGIN - upWidth, 51, upWidth, tr("up"),
					b -> openSection(section), false));
			List<Option> options = optionsIn(group);
			limitScroll(options.size());
			for (int i = first; i < Math.min(total, first + visible); i++) addRow(options.get(i), rowY(i));
		}
		updateButtons();
	}

	private void addSections(int x, int y, int available, boolean columns) {
		int gap = 4;
		int span = columns ? (available - gap - 10) / 2 : available - 10;
		Section[] sections = Section.values();
		Item[] icons = {Items.ENCHANTED_BOOK, Items.IRON_SWORD, Items.CROSSBOW, Items.SHIELD,
				Items.EXPERIENCE_BOTTLE, Items.FIREWORK_STAR};
		for (int i = 0; i < sections.length; i++) {
			Section item = sections[i];
			int px = x + 5 + (columns ? (i % 2) * (span + gap) : 0);
			int py = y + (columns ? i / 2 : i) * 23;
			ThemedButton entry = button(px, py, span, sectionLabel(item), b -> openSection(item), true);
			entry.highlight = item == section;
			entry.icon = new ItemStack(icons[i]);
			addContent(entry);
		}
	}

	private void openSection(Section target) {
		clearQuery();
		section = target;
		group = null;
		selected = null;
		drawer = false;
		first = 0;
		rebuildContent();
	}

	private void openGroup(Group target, Option focus) {
		clearQuery();
		section = target.section();
		group = target;
		selected = focus;
		drawer = false;
		first = focus == null ? 0 : optionsIn(target).indexOf(focus);
		rebuildContent();

		focusSelectedSetting();
	}

	private void focusSelectedSetting() {
		for (SettingRow row : rows) {
			if (row.option() == selected && row.control().active) {
				setFocused(row.control());
				row.control().setFocused(true);
				return;
			}
		}
	}

	private void clearQuery() {
		if (query.isEmpty()) return;
		search.setChangedListener(null);
		search.setText("");
		query = "";
		search.setChangedListener(this::searchChanged);
	}

	private void searchChanged(String value) {
		query = value;
		drawer = false;
		first = 0;
		rebuildContent();
	}

	private void addSearchResults() {
		String term = query.strip().toLowerCase(Locale.ROOT);
		List<Option> matches = Arrays.stream(Option.values())
				.filter(option -> option.key().contains(term)
						|| label(option).getString().toLowerCase(Locale.ROOT).contains(term))
				.toList();
		limitScroll(matches.size());
		for (int i = first; i < Math.min(total, first + visible); i++) {
			Option option = matches.get(i);
			Group target = ConfigLayout.group(option);
			ThemedButton result = button(panelX + 5, rowY(i), panelWidth - 15, label(option),
					b -> openGroup(target, option), true);
			result.setTooltip(Tooltip.of(path(target).copy().append("\n").append(option.key())));
			addContent(result);
		}
	}

	private boolean searching() {
		return !query.isBlank();
	}

	private static List<Option> optionsIn(Group group) {
		return Arrays.stream(Option.values()).filter(option -> ConfigLayout.group(option) == group).toList();
	}

	private void limitScroll(int count) {
		total = count;
		first = Math.max(0, Math.min(first, Math.max(0, total - visible)));
	}

	private int rowY(int index) {
		return listTop + (index - first) * rowHeight;
	}

	private void addRow(Option option, int y) {
		boolean stacked = rowHeight == 43;
		int right = panelX + panelWidth - 12;
		int resetWidth = Math.max(67, Math.max(textRenderer.getWidth(tr("default")), textRenderer.getWidth(tr("reset_one"))) + 8);
		int resetX = right - resetWidth;
		int controlWidth = panelWidth < 340 ? 82 : 108;
		int controlX = resetX - controlWidth - 6;
		int controlY = y + (stacked ? 17 : 2);
		ClickableWidget control;
		if (option.kind() == Option.Kind.BOOLEAN || option.kind() == Option.Kind.ENUM) {
			control = button(controlX, controlY, controlWidth, valueLabel(option), b -> {
				double value = currentValue(option);
				double next = option.kind() == Option.Kind.BOOLEAN ? 1 - value
						: value >= option.max() ? option.min() : value + 1;
				stage(option, formatNumber(next), next);
				b.setMessage(valueLabel(option));
			}, false);
		} else {
			TextFieldWidget editor = new TextFieldWidget(textRenderer, controlX, controlY, controlWidth, CONTROL_HEIGHT, label(option));
			editor.setMaxLength(20);
			editor.setText(drafts.containsKey(option) ? drafts.get(option).text() : formatNumber(currentValue(option)));
			editor.setChangedListener(input -> stage(option, input, numericValue(option, input)));
			control = editor;
		}
		control.active = editable(option);
		control.setTooltip(Tooltip.of(details(option)));
		addContent(control);
		ThemedButton reset = button(resetX, controlY, resetWidth, tr("reset_one"), b -> {
			stage(option, formatNumber(option.defaultValue()), option.defaultValue());
			selected = option;
			rebuildContent();
		}, false);
		addContent(reset);
		rows.add(new SettingRow(option, control, reset, y, stacked ? right : controlX - 13));
	}

	private void stage(Option option, String input, Double value) {
		if (!editable(option)) return;
		if (value != null && same(value, option.get(SummyEnchantmentConfig.get()))) {
			drafts.remove(option);
		} else {
			drafts.put(option, new Draft(input, value));
		}
		selected = option;
		notice = null;
		saveFailed = false;
		updateButtons();
	}

	private void confirmReset() {
		client.setScreen(new ConfirmScreen(confirmed -> {
			if (confirmed) {
				drafts.clear();
				for (Option option : Option.values()) {
					if (editable(option) && !same(option.get(SummyEnchantmentConfig.get()), option.defaultValue())) {
						drafts.put(option, new Draft(formatNumber(option.defaultValue()), option.defaultValue()));
					}
				}
				notice = null;
				saveFailed = false;
			}
			client.setScreen(this);
		}, tr("reset_confirm_title"), tr(remote() ? "reset_confirm_local" : "reset_confirm_body"),
				tr("reset_confirm"), tr("cancel")));
	}

	private void discardDrafts() {
		drafts.clear();
		notice = tr("discarded");
		saveFailed = false;
		rebuildContent();
	}

	private void applyDrafts() {
		Map<Option, Double> edits = new EnumMap<>(Option.class);
		for (Map.Entry<Option, Draft> entry : drafts.entrySet()) {
			if (entry.getValue().value() == null || !editable(entry.getKey())) return;
			edits.put(entry.getKey(), entry.getValue().value());
		}
		boolean clientOnly = remote();
		var server = client.getServer();
		if (server != null && edits.keySet().stream().anyMatch(option -> !option.clientOnly())) {
			// 单机玩法配置由集成服务端提交，成功后再广播给联机玩家。
			apply.active = false;
			discard.active = false;
			resetAll.active = false;
			for (SettingRow row : rows) {
				row.control().active = false;
				row.reset().active = false;
			}
			saving = true;
			server.execute(() -> {
				boolean saved = SummyEnchantmentConfig.commitEdits(edits, false);
				if (saved) ConfigSync.broadcast(server);
				client.execute(() -> finishApply(saved, edits));
			});
		} else {
			finishApply(SummyEnchantmentConfig.commitEdits(edits, clientOnly), edits);
		}
	}

	private void finishApply(boolean saved, Map<Option, Double> edits) {
		saving = false;
		saveFailed = !saved;
		notice = tr(saved ? "applied" : "save_failed");
		if (saved) {
			drafts.clear();
			if (edits.keySet().stream().anyMatch(Option::clientOnly)) {
				SummyEnchantmentClient.publishParticlePreference();
			}
		}
		if (client.currentScreen == this) rebuildContent();
	}

	private void updateButtons() {
		boolean invalid = drafts.values().stream().anyMatch(draft -> draft.value() == null);
		apply.active = !saving && !invalid && !drafts.isEmpty();
		discard.active = !saving && !drafts.isEmpty();
		resetAll.active = !saving && Arrays.stream(Option.values()).anyMatch(o -> editable(o) && !atDefault(o));
		for (SettingRow row : rows) {
			Option option = row.option();
			boolean defaultValue = atDefault(option);
			row.reset().active = editable(option) && !defaultValue;
			row.reset().setMessage(tr(defaultValue ? "default" : "reset_one"));
			row.reset().setTooltip(Tooltip.of(tr("default_value", displayedValue(option, option.defaultValue()))));
		}
	}

	private boolean atDefault(Option option) {
		return !invalid(option) && same(currentValue(option), option.defaultValue());
	}

	private boolean invalid(Option option) {
		return drafts.containsKey(option) && drafts.get(option).value() == null;
	}

	private double currentValue(Option option) {
		Draft draft = drafts.get(option);
		return draft != null && draft.value() != null ? draft.value() : option.get(SummyEnchantmentConfig.get());
	}

	private static Double numericValue(Option option, String text) {
		try {
			double value = Double.parseDouble(text);
			if (!Double.isFinite(value) || value < option.min() || value > option.max()) return null;
			if (option.kind() == Option.Kind.INTEGER && value != Math.rint(value)) return null;
			return value;
		} catch (NumberFormatException ignored) {
			return null;
		}
	}

	private boolean remote() {
		return client.getNetworkHandler() != null && client.getServer() == null;
	}

	private boolean editable(Option option) {
		return !saving && (option.clientOnly() || !remote());
	}

	@Override
	public void close() {
		if (saving) return;
		if (drawer) {
			drawer = false;
			rebuildContent();
		} else if (drafts.isEmpty()) {
			client.setScreen(parent);
		} else {
			client.setScreen(new ConfirmScreen(discarded -> {
				if (discarded) drafts.clear();
				client.setScreen(discarded ? parent : this);
			}, tr("leave_title"), tr("leave_body"), tr("discard"), tr("cancel")));
		}
	}

	@Override
	public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
		if (x >= panelX && y >= listTop && y < listBottom && vertical != 0) {
			int next = Math.max(0, Math.min(first + (vertical < 0 ? 1 : -1), total - visible));
			if (next != first) {
				first = next;
				rebuildContent();
				return true;
			}
		}
		return super.mouseScrolled(x, y, horizontal, vertical);
	}

	@Override
	public boolean mouseClicked(double x, double y, int mouseButton) {
		if (x >= panelX && x <= panelX + panelWidth && mouseButton == 0) {
			for (SettingRow row : rows) {
				if (y >= row.y() && y < row.y() + rowHeight - 2) {
					selected = row.option();
					break;
				}
			}
		}
		boolean handled = super.mouseClicked(x, y, mouseButton);
		if (client.currentScreen == this && getFocused() != null && !children().contains(getFocused())) {
			// 点击切换目录时，原版会把焦点交给已经被移除的结果按钮。
			setFocused(null);
			focusSelectedSetting();
		}
		return handled;
	}

	@Override
	public void renderBackground(DrawContext graphics, int mouseX, int mouseY, float delta) {
		// 由 render 在原生控件之前绘制一次，避免 1.21.1 背景模糊再次覆盖文字。
	}

	@Override
	public void render(DrawContext graphics, int mouseX, int mouseY, float delta) {
		graphics.fill(0, 0, width, height, BACKGROUND);
		graphics.fill(MARGIN, 4, width - MARGIN, 5, FOCUS);
		graphics.drawText(textRenderer, getTitle(), MARGIN, 11, TEXT, false);
		graphics.fill(panelX, narrow ? 74 : 50, panelX + panelWidth, listBottom + 1, PANEL);
		if (!narrow) graphics.fill(MARGIN, 50, panelX - 5, listBottom + 1, PANEL);
		int pathX = panelX + (narrow ? 84 : 6);
		Text breadcrumb = drawer ? tr("categories") : searching() ? tr("results", total)
				: group == null ? sectionLabel(section) : path(group);
		drawClipped(graphics, breadcrumb, pathX, 57, panelX + panelWidth - pathX - (group != null && !searching() && !drawer ? Math.max(64, textRenderer.getWidth(tr("up")) + 12) + 10 : 5), MUTED);
		if (searching() && total == 0 && !drawer) {
			graphics.drawText(textRenderer, tr("no_results"), panelX + 7, listTop + 7, MUTED, false);
		}
		SettingRow hovered = null;
		for (SettingRow row : rows) {
			Option option = row.option();
			boolean focus = selected == option || row.control().isFocused() || row.reset().isFocused();
			int start = panelX + 5;
			int edge = panelX + panelWidth - 9;
			int end = row.y() + rowHeight - 3;
			graphics.fill(start, row.y(), edge, end, focus ? FOCUS : ROW);
			graphics.fill(start + 1, row.y() + 1, edge - 1, end - 1, focus ? SELECTED : ROW);
			int color = invalid(option) ? ERROR : drafts.containsKey(option) ? AMBER : TEXT;
			Text name = label(option);
			String unit = unitKey(option);
			if (unit != null) name = tr("with_unit", name, tr("unit." + unit));
			drawClipped(graphics, name, start + 5, row.y() + (rowHeight == 43 ? 4 : 8),
					row.labelRight() - start - 5, color);
			if (drafts.containsKey(option)) {
				graphics.fill(start + 1, row.y() + 2, start + 3, end - 2, color);
			}
			if (mouseX >= start && mouseX < row.labelRight() && mouseY >= row.y() && mouseY < end) hovered = row;
		}
		if (total > visible) drawScrollbar(graphics);
		drawFooter(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		if (hovered != null) drawDetails(graphics, hovered.option(), mouseX, mouseY);
	}

	private void drawScrollbar(DrawContext graphics) {
		int y = listTop;
		int end = Math.max(y + 1, listBottom - 2);
		int track = end - y;
		int thumb = Math.min(track, Math.max(7, track * visible / total));
		int top = y + (track - thumb) * first / (total - visible);
		int x = panelX + panelWidth - 5;
		graphics.fill(x, y, x + 2, end, ROW);
		graphics.fill(x, top, x + 2, top + thumb, FOCUS);
	}

	private void drawFooter(DrawContext graphics) {
		int errors = (int) drafts.values().stream().filter(draft -> draft.value() == null).count();
		Text text = saving ? tr("saving") : errors > 0 ? tr("invalid_drafts", errors)
				: !drafts.isEmpty() && !saveFailed ? tr("pending", drafts.size())
				: notice != null ? notice : tr(remote() ? "remote_mode" : "local_mode");
		int color = errors > 0 || saveFailed ? ERROR : drafts.isEmpty() ? MUTED : AMBER;
		drawClipped(graphics, text, MARGIN, listBottom + 5, width - 2 * MARGIN, color);
	}

	private void drawDetails(DrawContext graphics, Option option, int x, int y) {
		graphics.drawOrderedTooltip(textRenderer, textRenderer.wrapLines(details(option), Math.max(100, Math.min(250, width - 28))), x, y);
	}

	private Text details(Option option) {
		var text = label(option).copy().append("\n").append(Text.translatable(option.tooltipKey()))
				.append("\n").append(tr("default_value", displayedValue(option, option.defaultValue())))
				.append("\n").append(tr(option.clientOnly() ? "client_scope" : "server_scope"))
				.append("\n").append(option.key());
		if (option.kind() == Option.Kind.DOUBLE || option.kind() == Option.Kind.INTEGER) {
			text.append("\n").append(tr("range", formatNumber(option.min()), formatNumber(option.max())));
		}
		if (drafts.containsKey(option)) text.append("\n").append(tr("pending_one"));
		return text;
	}

	private Text valueLabel(Option option) {
		return displayedValue(option, currentValue(option));
	}

	private static Text displayedValue(Option option, double value) {
		if (option.kind() == Option.Kind.BOOLEAN) {
			return Text.translatable(value >= 0.5 ? "text.summy_enchantment.value.on"
					: "text.summy_enchantment.value.off");
		}
		if (option.kind() != Option.Kind.ENUM) return Text.literal(formatNumber(value));
		int index = (int) value;
		if (option == Option.MELEE_PARTICLE_EFFECT) return Text.translatable(MeleeParticleLevels.nameKey(index));
		if (option == Option.NIMBLE_STEPS_SOUND) return Text.translatable(DodgeSoundStyle.nameKey(index));
		return Text.literal(index + " ").append(Text.translatable(ArrowParticleStyle.nameKey(index)));
	}

	private static String unitKey(Option option) {
		String key = option.key();
		if (key.contains("_seconds")) return "seconds";
		if (key.endsWith("_per_tick")) return "per_tick";
		if (key.endsWith("_ticks")) return "ticks";
		if (key.endsWith("_degrees")) return "degrees";
		if ((key.endsWith("_distance") && option.kind() == Option.Kind.INTEGER) || key.endsWith("_radius")) return "blocks";
		if (key.equals("anvil_max_cost_level")) return "levels";
		if (key.endsWith("_stacks")) return "stacks";
		return null;
	}

	private static String formatNumber(double value) {
		return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
	}

	private static boolean same(double first, double second) {
		return first == second;
	}

	private void drawClipped(DrawContext graphics, Text text, int x, int y, int max, int color) {
		if (max < 8) return;
		String value = text.getString();
		if (textRenderer.getWidth(value) > max) value = textRenderer.trimToWidth(value, max - textRenderer.getWidth("…")) + "…";
		graphics.drawText(textRenderer, value, x, y, color, false);
	}

	private void addContent(ClickableWidget widget) {
		content.add(widget);
		addDrawableChild(widget);
	}

	private ThemedButton button(int x, int y, int w, Text text, ButtonWidget.PressAction action, boolean left) {
		return new ThemedButton(x, y, w, text, action, left);
	}

	private static Text tr(String key, Object... args) {
		return Text.translatable(PREFIX + key, args);
	}

	private static Text label(Option option) {
		return Text.translatable(option.translationKey());
	}

	private static Text sectionLabel(Section section) {
		return tr("section." + section.key());
	}

	private static Text groupLabel(Group group) {
		return tr("group." + group.key());
	}

	private static Text path(Group group) {
		return tr("path", sectionLabel(group.section()), groupLabel(group));
	}

	private record Draft(String text, Double value) {
	}

	private record SettingRow(Option option, ClickableWidget control, ThemedButton reset, int y, int labelRight) {
	}

	private final class ThemedButton extends ButtonWidget {
		private final boolean left;
		private boolean highlight;
		private boolean primary;
		private ItemStack icon = ItemStack.EMPTY;

		private ThemedButton(int x, int y, int width, Text text, PressAction action, boolean left) {
			super(x, y, width, CONTROL_HEIGHT, text, action, DEFAULT_NARRATION_SUPPLIER);
			this.left = left;
		}

		@Override
		protected void renderWidget(DrawContext graphics, int mouseX, int mouseY, float delta) {
			int x = getX();
			int y = getY();
			boolean focused = highlight || active && (isHovered() || isFocused());
			boolean emphasis = active && primary;
			int fill = emphasis ? FOCUS : focused ? SELECTED : ROW;
			int color = emphasis ? BACKGROUND : active ? TEXT : MUTED;
			graphics.fill(x, y, x + getWidth(), y + getHeight(), focused || emphasis ? FOCUS : EDGE);
			graphics.fill(x + 1, y + 1, x + getWidth() - 1, y + getHeight() - 1, fill);
			int padding = icon.isEmpty() ? 5 : 23;
			if (!icon.isEmpty()) graphics.drawItem(icon, x + 3, y + 2);
			int measured = Math.min(textRenderer.getWidth(getMessage()), getWidth() - padding - 5);
			int offset = left ? padding : Math.max(padding, (getWidth() - measured) / 2);
			drawClipped(graphics, getMessage(), x + offset, y + 6, getWidth() - offset - 4, color);
		}
	}
}
