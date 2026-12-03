package com.summy.enchantment.client;

import com.summy.enchantment.config.ArrowParticleStyle;
import com.summy.enchantment.config.ConfigLayout;
import com.summy.enchantment.config.ConfigLayout.Group;
import com.summy.enchantment.config.ConfigLayout.Section;
import com.summy.enchantment.config.CustomParticle;
import com.summy.enchantment.config.DodgeSoundStyle;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.config.SummyEnchantmentConfig.Option;
import com.summy.enchantment.network.ConfigSync;
import com.summy.enchantment.particle.MeleeParticleLevels;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import org.lwjgl.glfw.GLFW;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** SE 原生配置页。编辑值在应用前只保留在当前页面。 */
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
	private static final Pattern INTEGER_INPUT = Pattern.compile("-?[0-9]*");
	private static final Pattern DECIMAL_INPUT = Pattern.compile("-?[0-9]*(?:\\.[0-9]{0,2})?");
	private static final String PREFIX = "text.summy_enchantment.config.";

	private final Screen parent;
	private final Map<Option, Draft> drafts = new EnumMap<>(Option.class);
	private final Map<Option, CustomParticle> customDrafts = new EnumMap<>(Option.class);
	private final List<AbstractWidget> content = new ArrayList<>();
	private final List<SettingRow> rows = new ArrayList<>();
	private Section section = Section.GENERAL;
	private Group group;
	private Option selected;
	private String query = "";
	private Component notice;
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
	private EditBox search;
	private ThemedButton apply;
	private ThemedButton discard;
	private ThemedButton resetAll;
	private Dropdown dropdown;

	public SummyEnchantmentConfigScreen(Screen parent) {
		super(tr("title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		narrow = width < 500;
		if (!narrow) drawer = false;
		int clearWidth = Math.max(48, font.width(tr("clear")) + 10);
		search = new EditBox(font, MARGIN, 25, width - 2 * MARGIN - clearWidth - 5,
				CONTROL_HEIGHT, tr("search"));
		search.setMaxLength(96);
		search.setValue(query);
		search.setHint(tr("search"));
		addRenderableWidget(search);
		search.setResponder(this::searchChanged);
		addRenderableWidget(button(width - MARGIN - clearWidth, 25, clearWidth, tr("clear"),
				b -> search.setValue(""), false));
		boolean wrapFooter = width < 360;
		int footerY = height - 26;
		int upperY = wrapFooter ? footerY - 23 : footerY;
		int footerWidth = Math.min(126, (width - 2 * MARGIN - 12) / (wrapFooter ? 2 : 4));
		listBottom = upperY - 18;
		addRenderableWidget(button(MARGIN, upperY, footerWidth, tr("back"), b -> onClose(), false));
		resetAll = addRenderableWidget(button(MARGIN + footerWidth + 4, upperY, footerWidth,
				tr("reset_all"), b -> confirmReset(), false));
		discard = addRenderableWidget(button(width - MARGIN - 2 * footerWidth - 4, footerY, footerWidth,
				tr("discard"), b -> discardDrafts(), false));
		apply = addRenderableWidget(button(width - MARGIN - footerWidth, footerY, footerWidth,
				tr("apply"), b -> applyDrafts(), false));
		apply.primary = true;
		content.clear();
		rebuildContent();
	}

	private void rebuildContent() {
		closeDropdown(false);
		for (AbstractWidget widget : content) {
			if (getFocused() == widget) setFocused(null);
			removeWidget(widget);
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
			int upWidth = Math.max(64, font.width(tr("up")) + 12);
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
		search.setResponder(null);
		search.setValue("");
		query = "";
		search.setResponder(this::searchChanged);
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
			result.setTooltip(Tooltip.create(path(target).copy().append("\n").append(option.key())));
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
		int resetWidth = Math.max(67, Math.max(font.width(tr("default")), font.width(tr("reset_one"))) + 8);
		int resetX = right - resetWidth;
		int controlWidth = panelWidth < 340 ? 82 : 108;
		int controlX = resetX - controlWidth - 6;
		int controlY = y + (stacked ? 17 : 2);
		AbstractWidget control;
		if (option.kind() == Option.Kind.ENUM) {
			ThemedButton trigger = button(controlX, controlY, controlWidth, valueLabel(option),
					b -> openDropdown(option, (ThemedButton) b), true);
			trigger.dropdownIndicator = true;
			control = trigger;
		} else if (option.kind() == Option.Kind.BOOLEAN) {
			control = button(controlX, controlY, controlWidth, valueLabel(option), b -> {
				double next = 1 - currentValue(option);
				stage(option, formatNumber(option, next), next);
				b.setMessage(valueLabel(option));
			}, false);
		} else {
			EditBox editor = new EditBox(font, controlX, controlY, controlWidth, CONTROL_HEIGHT, label(option));
			editor.setMaxLength(20);
			Pattern inputPattern = option.kind() == Option.Kind.INTEGER ? INTEGER_INPUT : DECIMAL_INPUT;
			editor.setFilter(input -> inputPattern.matcher(input).matches());
			editor.setValue(drafts.containsKey(option) ? drafts.get(option).text() : formatNumber(option, currentValue(option)));
			editor.setResponder(input -> stageNumber(option, input));
			control = editor;
		}
		control.active = editable(option);
		control.setTooltip(Tooltip.create(details(option)));
		addContent(control);
		ThemedButton reset = button(resetX, controlY, resetWidth, tr("reset_one"), b -> {
			if (particleOption(option)) stageParticleDescription(option, CustomParticle.EMPTY);
			stage(option, formatNumber(option, option.defaultValue()), option.defaultValue());
			selected = option;
			rebuildContent();
		}, false);
		addContent(reset);
		rows.add(new SettingRow(option, control, reset, y, stacked ? right : controlX - 13));
	}

	private void stage(Option option, String input, Double value) {
		if (!editable(option)) return;
		if (value != null && same(option, value, option.get(SummyEnchantmentConfig.get()))) {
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
		minecraft.setScreen(new ConfirmScreen(confirmed -> {
			if (confirmed) {
				drafts.clear();
				customDrafts.clear();
				for (Option option : Option.values()) {
					if (editable(option) && particleOption(option)) {
						stageParticleDescription(option, CustomParticle.EMPTY);
					}
					if (editable(option) && !same(option, option.get(SummyEnchantmentConfig.get()), option.defaultValue())) {
						drafts.put(option, new Draft(formatNumber(option, option.defaultValue()), option.defaultValue()));
					}
				}
				notice = null;
				saveFailed = false;
			}
			minecraft.setScreen(this);
		}, tr("reset_confirm_title"), tr(remote() ? "reset_confirm_local" : "reset_confirm_body"),
				tr("reset_confirm"), tr("cancel")));
	}

	private void discardDrafts() {
		drafts.clear();
		customDrafts.clear();
		notice = tr("discarded");
		saveFailed = false;
		rebuildContent();
	}

	private void applyDrafts() {
		Map<Option, Double> edits = new EnumMap<>(Option.class);
		Map<Option, CustomParticle> particleEdits = new EnumMap<>(customDrafts);
		for (Map.Entry<Option, Draft> entry : drafts.entrySet()) {
			if (entry.getValue().value() == null || !editable(entry.getKey())) return;
			edits.put(entry.getKey(), entry.getValue().value());
		}
		boolean clientOnly = remote();
		var server = minecraft.getSingleplayerServer();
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
				boolean saved = SummyEnchantmentConfig.commitEdits(edits, particleEdits, false);
				if (saved) ConfigSync.broadcast(server);
				minecraft.execute(() -> finishApply(saved, edits, particleEdits));
			});
		} else {
			finishApply(SummyEnchantmentConfig.commitEdits(edits, particleEdits, clientOnly), edits, particleEdits);
		}
	}

	private void finishApply(boolean saved, Map<Option, Double> edits, Map<Option, CustomParticle> particleEdits) {
		saving = false;
		saveFailed = !saved;
		notice = tr(saved ? "applied" : "save_failed");
		if (saved) {
			drafts.clear();
			customDrafts.clear();
			if (!particleEdits.isEmpty() || edits.keySet().stream().anyMatch(Option::clientOnly)) {
				SummyEnchantmentClient.publishParticlePreference();
			}
		}
		if (minecraft.screen == this) rebuildContent();
	}

	private void updateButtons() {
		boolean invalid = drafts.values().stream().anyMatch(draft -> draft.value() == null);
		apply.active = !saving && !invalid && hasDrafts();
		discard.active = !saving && hasDrafts();
		resetAll.active = !saving && Arrays.stream(Option.values()).anyMatch(o -> editable(o) && !atDefault(o));
		for (SettingRow row : rows) {
			Option option = row.option();
			boolean defaultValue = atDefault(option);
			row.reset().active = editable(option) && !defaultValue;
			row.reset().setMessage(tr(defaultValue ? "default" : "reset_one"));
			row.reset().setTooltip(Tooltip.create(tr("default_value", displayedValue(option, option.defaultValue()))));
		}
	}

	private boolean atDefault(Option option) {
		return !invalid(option) && same(option, currentValue(option), option.defaultValue())
				&& (!particleOption(option) || currentParticle(option).equals(CustomParticle.EMPTY));
	}

	private static boolean particleOption(Option option) {
		return option == Option.ARROW_PARTICLE || option == Option.MELEE_PARTICLE
				|| option == Option.MELEE_SWEEP_PARTICLE || option == Option.SURPRISE_PARTICLE
				|| option == Option.DEATH_PARTICLE;
	}

	private CustomParticle currentParticle(Option option) {
		return customDrafts.getOrDefault(option, SummyEnchantmentConfig.get().customParticle(option));
	}

	private void stageParticleDescription(Option option, CustomParticle particle) {
		if (particle.equals(SummyEnchantmentConfig.get().customParticle(option))) {
			customDrafts.remove(option);
		} else {
			customDrafts.put(option, particle);
		}
	}

	private boolean hasDraft(Option option) {
		return drafts.containsKey(option) || customDrafts.containsKey(option);
	}

	private boolean hasDrafts() {
		return !drafts.isEmpty() || !customDrafts.isEmpty();
	}

	private long pendingCount() {
		return Arrays.stream(Option.values()).filter(this::hasDraft).count();
	}

	private boolean invalid(Option option) {
		return drafts.containsKey(option) && drafts.get(option).value() == null;
	}

	private double currentValue(Option option) {
		Draft draft = drafts.get(option);
		return draft != null && draft.value() != null ? draft.value() : option.get(SummyEnchantmentConfig.get());
	}

	private void stageNumber(Option option, String input) {
		Double value = numericValue(option, input);
		double saved = option.get(SummyEnchantmentConfig.get());
		if (value != null && value.equals(numericValue(option, formatNumber(option, saved)))) {
			// 输入回界面原值时，保留旧配置在文件中的精度。
			value = saved;
		}
		stage(option, input, value);
	}

	private static Double numericValue(Option option, String input) {
		try {
			BigDecimal number = new BigDecimal(input);
			double value = (percentInput(option) ? number.movePointLeft(2) : number).doubleValue();
			return value < option.min() || value > option.max() ? null : value;
		} catch (NumberFormatException ignored) {
			return null;
		}
	}

	private boolean remote() {
		return minecraft.getConnection() != null && minecraft.getSingleplayerServer() == null;
	}

	private boolean editable(Option option) {
		return !saving && (option.clientOnly() || !remote());
	}

	@Override
	public void onClose() {
		if (saving) return;
		if (drawer) {
			drawer = false;
			rebuildContent();
		} else if (!hasDrafts()) {
			minecraft.setScreen(parent);
		} else {
			minecraft.setScreen(new ConfirmScreen(discarded -> {
				if (discarded) {
					drafts.clear();
					customDrafts.clear();
				}
				minecraft.setScreen(discarded ? parent : this);
			}, tr("leave_title"), tr("leave_body"), tr("discard"), tr("cancel")));
		}
	}

	@Override
	public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
		if (dropdown != null) {
			if (vertical != 0) dropdown.scroll(vertical < 0 ? 1 : -1);
			return true;
		}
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
		if (dropdown != null) {
			if (mouseButton == 0) {
				for (ThemedButton choice : dropdown.choices) {
					if (choice.isMouseOver(x, y)) {
						choice.onPress();
						return true;
					}
				}
				closeDropdown(true);
			}
			return true;
		}
		if (x >= panelX && x <= panelX + panelWidth && mouseButton == 0) {
			for (SettingRow row : rows) {
				if (y >= row.y() && y < row.y() + rowHeight - 2) {
					selected = row.option();
					break;
				}
			}
		}
		boolean handled = super.mouseClicked(x, y, mouseButton);
		if (dropdown != null) {
			// 原版点击结束时会把焦点交还给触发按钮，再交给列表的当前项。
			dropdown.focusVisibleChoice();
		} else if (minecraft.screen == this && getFocused() != null && !children().contains(getFocused())) {
			// 点击切换目录时，原版会把焦点交给已经被移除的结果按钮。
			setFocused(null);
			focusSelectedSetting();
		}
		return handled;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (dropdown == null) return super.keyPressed(keyCode, scanCode, modifiers);
		switch (keyCode) {
			case GLFW.GLFW_KEY_ESCAPE -> closeDropdown(true);
			case GLFW.GLFW_KEY_UP -> dropdown.move(-1);
			case GLFW.GLFW_KEY_DOWN -> dropdown.move(1);
			case GLFW.GLFW_KEY_HOME -> dropdown.focus(dropdown.min);
			case GLFW.GLFW_KEY_END -> dropdown.focus(dropdown.max);
			case GLFW.GLFW_KEY_TAB -> dropdown.move((modifiers & GLFW.GLFW_MOD_SHIFT) == 0 ? 1 : -1);
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> dropdown.choose(dropdown.focused);
		}
		return true;
	}

	private void openDropdown(Option option, ThemedButton trigger) {
		selected = option;
		dropdown = new Dropdown(option, trigger);
		dropdown.focus((int) currentValue(option));
	}

	private void closeDropdown(boolean restoreFocus) {
		if (dropdown == null) return;
		ThemedButton trigger = dropdown.trigger;
		dropdown.clearChoices();
		dropdown = null;
		if (restoreFocus) {
			setFocused(trigger);
			trigger.setFocused(true);
		}
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		// 由 render 在原生控件之前绘制一次，避免 1.21.1 背景模糊再次覆盖文字。
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		graphics.fill(0, 0, width, height, BACKGROUND);
		graphics.fill(MARGIN, 4, width - MARGIN, 5, FOCUS);
		graphics.drawString(font, getTitle(), MARGIN, 11, TEXT, false);
		graphics.fill(panelX, narrow ? 74 : 50, panelX + panelWidth, listBottom + 1, PANEL);
		if (!narrow) graphics.fill(MARGIN, 50, panelX - 5, listBottom + 1, PANEL);
		int pathX = panelX + (narrow ? 84 : 6);
		Component breadcrumb = drawer ? tr("categories") : searching() ? tr("results", total)
				: group == null ? sectionLabel(section) : path(group);
		drawClipped(graphics, breadcrumb, pathX, 57, panelX + panelWidth - pathX - (group != null && !searching() && !drawer ? Math.max(64, font.width(tr("up")) + 12) + 10 : 5), MUTED);
		if (searching() && total == 0 && !drawer) {
			graphics.drawString(font, tr("no_results"), panelX + 7, listTop + 7, MUTED, false);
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
			int color = invalid(option) ? ERROR : hasDraft(option) ? AMBER : TEXT;
			Component name = label(option);
			String unit = unitKey(option);
			if (unit != null) name = tr("with_unit", name, tr("unit." + unit));
			drawClipped(graphics, name, start + 5, row.y() + (rowHeight == 43 ? 4 : 8),
					row.labelRight() - start - 5, color);
			if (hasDraft(option)) {
				graphics.fill(start + 1, row.y() + 2, start + 3, end - 2, color);
			}
			if (mouseX >= start && mouseX < row.labelRight() && mouseY >= row.y() && mouseY < end) hovered = row;
		}
		if (total > visible) drawScrollbar(graphics);
		drawFooter(graphics);
		if (dropdown != null) {
			super.render(graphics, -1, -1, delta);
			// 原版文本框的文字自带 Z 偏移，弹出层在其上方绘制。
			graphics.pose().pushPose();
			graphics.pose().translate(0, 0, 400);
			dropdown.render(graphics, mouseX, mouseY, delta);
			graphics.pose().popPose();
		} else {
			super.render(graphics, mouseX, mouseY, delta);
			if (hovered != null) drawDetails(graphics, hovered.option(), mouseX, mouseY);
		}
	}

	private void drawScrollbar(GuiGraphics graphics) {
		int y = listTop;
		int end = Math.max(y + 1, listBottom - 2);
		int track = end - y;
		int thumb = Math.min(track, Math.max(7, track * visible / total));
		int top = y + (track - thumb) * first / (total - visible);
		int x = panelX + panelWidth - 5;
		graphics.fill(x, y, x + 2, end, ROW);
		graphics.fill(x, top, x + 2, top + thumb, FOCUS);
	}

	private void drawFooter(GuiGraphics graphics) {
		int errors = (int) drafts.values().stream().filter(draft -> draft.value() == null).count();
		Component text = saving ? tr("saving") : errors > 0 ? tr("invalid_drafts", errors)
				: hasDrafts() && !saveFailed ? tr("pending", pendingCount())
				: notice != null ? notice : tr(remote() ? "remote_mode" : "local_mode");
		int color = errors > 0 || saveFailed ? ERROR : !hasDrafts() ? MUTED : AMBER;
		drawClipped(graphics, text, MARGIN, listBottom + 5, width - 2 * MARGIN, color);
	}

	private void drawDetails(GuiGraphics graphics, Option option, int x, int y) {
		graphics.renderTooltip(font, font.split(details(option), Math.max(100, Math.min(250, width - 28))), x, y);
	}

	private Component details(Option option) {
		var text = label(option).copy().append("\n").append(Component.translatable(option.tooltipKey()))
				.append("\n").append(tr("default_value", displayedValue(option, option.defaultValue())))
				.append("\n").append(tr(option.clientOnly() ? "client_scope" : "server_scope"))
				.append("\n").append(option.key());
		if (option.kind() == Option.Kind.DOUBLE || option.kind() == Option.Kind.INTEGER) {
			text.append("\n").append(tr("range", displayedValue(option, option.min()), displayedValue(option, option.max())));
		}
		if (particleOption(option) && !currentParticle(option).equals(CustomParticle.EMPTY)) {
			CustomParticle particle = currentParticle(option);
			text.append("\n").append(tr("custom_description", particle.id(),
					particle.parameters().isEmpty() ? tr("custom_no_parameters") : particle.parameters()));
		}
		if (hasDraft(option)) text.append("\n").append(tr("pending_one"));
		return text;
	}

	private Component valueLabel(Option option) {
		return displayedValue(option, currentValue(option));
	}

	private static Component displayedValue(Option option, double value) {
		if (option.kind() == Option.Kind.BOOLEAN) {
			return Component.translatable(value >= 0.5 ? "text.summy_enchantment.value.on"
					: "text.summy_enchantment.value.off");
		}
		if (option.kind() != Option.Kind.ENUM) return Component.literal(formatNumber(option, value) + (percentInput(option) ? "%" : ""));
		int index = (int) value;
		if (option == Option.MELEE_PARTICLE_EFFECT) return Component.translatable(MeleeParticleLevels.nameKey(index));
		if (option == Option.NIMBLE_STEPS_SOUND) return Component.translatable(DodgeSoundStyle.nameKey(index));
		return Component.literal(index + " ").append(Component.translatable(ArrowParticleStyle.nameKey(index)));
	}

	private static String unitKey(Option option) {
		if (percentInput(option)) return "percent";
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

	private static boolean percentInput(Option option) {
		return option == Option.DEATHS_BLESSING_DAMAGE_BONUS_PER_PERCENT
				|| option == Option.DEATHS_BLESSING_RESIST_PER_PERCENT;
	}

	private static boolean storedAsFloat(Option option) {
		// 电刃半径是唯一以 double 保存的小数项，其余按 float 的有效数字显示和比较。
		return option.kind() == Option.Kind.DOUBLE && option != Option.ELECTRIC_BLADE_RADIUS;
	}

	private static String formatNumber(Option option, double value) {
		BigDecimal number = storedAsFloat(option) ? new BigDecimal(Float.toString((float) value))
				: BigDecimal.valueOf(value);
		if (percentInput(option)) number = number.movePointRight(2);
		return number.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
	}

	private static boolean same(Option option, double first, double second) {
		return storedAsFloat(option) ? (float) first == (float) second : first == second;
	}

	private void drawClipped(GuiGraphics graphics, Component text, int x, int y, int max, int color) {
		if (max < 8) return;
		String value = text.getString();
		if (font.width(value) > max) value = font.plainSubstrByWidth(value, max - font.width("…")) + "…";
		graphics.drawString(font, value, x, y, color, false);
	}

	private void addContent(AbstractWidget widget) {
		content.add(widget);
		addRenderableWidget(widget);
	}

	private ThemedButton button(int x, int y, int w, Component text, Button.OnPress action, boolean left) {
		return new ThemedButton(x, y, w, text, action, left);
	}

	private static Component tr(String key, Object... args) {
		return Component.translatable(PREFIX + key, args);
	}

	private static Component label(Option option) {
		return Component.translatable(option.translationKey());
	}

	private static Component sectionLabel(Section section) {
		return tr("section." + section.key());
	}

	private static Component groupLabel(Group group) {
		return tr("group." + group.key());
	}

	private static Component path(Group group) {
		return tr("path", sectionLabel(group.section()), groupLabel(group));
	}

	private record Draft(String text, Double value) {
	}

	private record SettingRow(Option option, AbstractWidget control, ThemedButton reset, int y, int labelRight) {
	}

	/** 使用原生按钮承载选项，弹出期间由列表独占输入。 */
	private final class Dropdown {
		private final Option option;
		private final ThemedButton trigger;
		private final List<ThemedButton> choices = new ArrayList<>();
		private final int min;
		private final int max;
		private final int x;
		private final int y;
		private final int popupWidth;
		private final int capacity;
		private int firstChoice;
		private int focused;

		private Dropdown(Option option, ThemedButton trigger) {
			this.option = option;
			this.trigger = trigger;
			min = (int) option.min();
			max = (int) option.max();
			int widest = trigger.getWidth();
			for (int value = min; value <= max; value++) {
				widest = Math.max(widest, font.width(displayedValue(option, value)) + 12);
			}
			popupWidth = Math.min(widest + 6, width - 2 * MARGIN);
			x = Math.max(MARGIN, trigger.getX() + trigger.getWidth() - popupWidth);
			int below = trigger.getY() + CONTROL_HEIGHT + 2;
			int belowSpace = listBottom - below - 1;
			int aboveSpace = trigger.getY() - listTop - 2;
			boolean opensBelow = belowSpace >= (max - min + 1) * CONTROL_HEIGHT || belowSpace >= aboveSpace;
			capacity = Math.max(1, Math.min(max - min + 1, (opensBelow ? belowSpace : aboveSpace) / CONTROL_HEIGHT));
			y = opensBelow ? below : trigger.getY() - 2 - capacity * CONTROL_HEIGHT;
			firstChoice = min;
		}

		private void focus(int value) {
			focused = Math.max(min, Math.min(max, value));
			firstChoice = Math.max(focused - capacity + 1, Math.min(firstChoice, focused));
			rebuildChoices();
		}

		private void move(int direction) {
			focus(focused + direction);
		}

		private void scroll(int direction) {
			int next = Math.max(min, Math.min(max - capacity + 1, firstChoice + direction));
			if (next == firstChoice) return;
			firstChoice = next;
			focused = Math.max(firstChoice, Math.min(firstChoice + capacity - 1, focused));
			rebuildChoices();
		}

		private void rebuildChoices() {
			clearChoices();
			int current = (int) currentValue(option);
			for (int i = 0; i < capacity; i++) {
				int value = firstChoice + i;
				ThemedButton choice = button(x + 1, y + i * CONTROL_HEIGHT, popupWidth - 7,
						displayedValue(option, value), b -> choose(value), true);
				choice.highlight = value == current;
				choices.add(addWidget(choice));
			}
			focusVisibleChoice();
		}

		private void focusVisibleChoice() {
			ThemedButton choice = choices.get(focused - firstChoice);
			setFocused(choice);
			choice.setFocused(true);
		}

		private void clearChoices() {
			for (ThemedButton choice : choices) {
				if (getFocused() == choice) setFocused(null);
				removeWidget(choice);
			}
			choices.clear();
		}

		private void choose(int value) {
			if (particleOption(option) && value == ArrowParticleStyle.CUSTOM.index()) {
				closeDropdown(false);
				minecraft.setScreen(new CustomParticleEditor(option));
				return;
			}
			stage(option, formatNumber(option, value), (double) value);
			trigger.setMessage(valueLabel(option));
			closeDropdown(true);
		}

		private void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
			int popupHeight = capacity * CONTROL_HEIGHT;
			graphics.fill(x, y - 1, x + popupWidth, y + popupHeight + 1, EDGE);
			graphics.fill(x + 1, y, x + popupWidth - 1, y + popupHeight, PANEL);
			for (ThemedButton choice : choices) choice.render(graphics, mouseX, mouseY, delta);
			int count = max - min + 1;
			if (capacity < count) {
				int thumb = Math.max(5, popupHeight * capacity / count);
				int top = y + (popupHeight - thumb) * (firstChoice - min) / (count - capacity);
				graphics.fill(x + popupWidth - 4, top, x + popupWidth - 2, top + thumb, FOCUS);
			}
		}
	}

	/** 子页仅回传父页草稿，取消和返回都保留父页原有编辑。 */
	private final class CustomParticleEditor extends Screen {
		private static final int RESULT_HEIGHT = 23;
		private final Option option;
		private final List<String> registeredIds = CustomParticleEffects.ids();
		private final List<ThemedButton> resultButtons = new ArrayList<>();
		private List<String> matches = List.of();
		private String idInput;
		private String parametersInput;
		private String registryQuery = "";
		private String validationError;
		private EditBox particleId;
		private EditBox parameters;
		private EditBox registrySearch;
		private ThemedButton use;
		private int bodyX;
		private int bodyWidth;
		private int resultsTop;
		private int resultsBottom;
		private int resultCapacity;
		private int firstResult;

		private CustomParticleEditor(Option option) {
			super(tr("custom_title"));
			this.option = option;
			CustomParticle particle = currentParticle(option);
			idInput = particle.id();
			parametersInput = particle.parameters();
		}

		@Override
		protected void init() {
			bodyX = Math.max(MARGIN, (width - 620) / 2);
			bodyWidth = width - 2 * bodyX;
			particleId = new EditBox(font, bodyX, 51, bodyWidth, CONTROL_HEIGHT, tr("custom_id"));
			particleId.setMaxLength(CustomParticle.MAX_ID_LENGTH);
			particleId.setValue(idInput);
			particleId.setHint(tr("custom_id_hint"));
			particleId.setResponder(value -> {
				idInput = value;
				validateParticle();
			});
			addRenderableWidget(particleId);
			parameters = new EditBox(font, bodyX, 85, bodyWidth, CONTROL_HEIGHT, tr("custom_parameters"));
			parameters.setMaxLength(CustomParticle.MAX_PARAMETERS_LENGTH);
			parameters.setValue(parametersInput);
			parameters.setHint(tr("custom_parameters_hint"));
			parameters.setTooltip(Tooltip.create(tr("custom_parameters_help")));
			parameters.setResponder(value -> {
				parametersInput = value;
				validateParticle();
			});
			addRenderableWidget(parameters);
			registrySearch = new EditBox(font, bodyX, 119, bodyWidth, CONTROL_HEIGHT, tr("custom_search"));
			registrySearch.setMaxLength(CustomParticle.MAX_ID_LENGTH);
			registrySearch.setValue(registryQuery);
			registrySearch.setHint(tr("custom_search"));
			registrySearch.setTooltip(Tooltip.create(tr("custom_search_help")));
			registrySearch.setResponder(this::filterResults);
			addRenderableWidget(registrySearch);
			int buttonWidth = Math.min(160, (bodyWidth - 6) / 2);
			addRenderableWidget(button(bodyX, height - 26, buttonWidth, tr("cancel"), b -> onClose(), false));
			use = addRenderableWidget(button(bodyX + bodyWidth - buttonWidth, height - 26, buttonWidth,
					tr("custom_use"), b -> acceptParticle(), false));
			use.primary = true;
			use.setTooltip(Tooltip.create(tr("custom_draft_help")));
			resultsTop = 145;
			resultsBottom = height - 62;
			resultCapacity = Math.max(0, (resultsBottom - resultsTop) / RESULT_HEIGHT);
			resultButtons.clear();
			refreshMatches();
			validateParticle();
			setFocused(particleId);
		}

		private void filterResults(String value) {
			registryQuery = value;
			firstResult = 0;
			refreshMatches();
		}

		private void refreshMatches() {
			String term = registryQuery.strip().toLowerCase(Locale.ROOT);
			matches = registeredIds.stream().filter(id -> id.toLowerCase(Locale.ROOT).contains(term)).toList();
			rebuildResults();
		}

		private void rebuildResults() {
			for (ThemedButton result : resultButtons) {
				if (getFocused() == result) setFocused(null);
				removeWidget(result);
			}
			resultButtons.clear();
			firstResult = Math.max(0, Math.min(firstResult, Math.max(0, matches.size() - resultCapacity)));
			for (int i = firstResult; i < Math.min(matches.size(), firstResult + resultCapacity); i++) {
				String id = matches.get(i);
				ThemedButton result = button(bodyX, resultsTop + (i - firstResult) * RESULT_HEIGHT, bodyWidth - 7,
						Component.literal(id), b -> particleId.setValue(id), true);
				result.highlight = id.equals(idInput.strip());
				result.setTooltip(Tooltip.create(Component.literal(id)));
				resultButtons.add(addRenderableWidget(result));
			}
		}

		private void validateParticle() {
			validationError = CustomParticleEffects.validationError(new CustomParticle(idInput, parametersInput));
			if (use != null) use.active = validationError == null;
			for (ThemedButton result : resultButtons) {
				result.highlight = result.getMessage().getString().equals(idInput.strip());
			}
		}

		private void acceptParticle() {
			validateParticle();
			if (validationError != null || !editable(option)) return;
			stageParticleDescription(option, new CustomParticle(idInput, parametersInput));
			stage(option, formatNumber(option, ArrowParticleStyle.CUSTOM.index()), (double) ArrowParticleStyle.CUSTOM.index());
			minecraft.setScreen(SummyEnchantmentConfigScreen.this);
		}

		@Override
		public void onClose() {
			minecraft.setScreen(SummyEnchantmentConfigScreen.this);
		}

		@Override
		public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
			if (x >= bodyX && x <= bodyX + bodyWidth && y >= resultsTop && y < resultsBottom && vertical != 0) {
				firstResult += vertical < 0 ? 1 : -1;
				rebuildResults();
				return true;
			}
			return super.mouseScrolled(x, y, horizontal, vertical);
		}

		@Override
		public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
			if (keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
				firstResult += keyCode == GLFW.GLFW_KEY_PAGE_DOWN ? Math.max(1, resultCapacity) : -Math.max(1, resultCapacity);
				rebuildResults();
				return true;
			}
			return super.keyPressed(keyCode, scanCode, modifiers);
		}

		@Override
		public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
			// 统一由当前页面绘制背景。
		}

		@Override
		public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
			graphics.fill(0, 0, width, height, BACKGROUND);
			graphics.fill(bodyX, 4, bodyX + bodyWidth, 5, FOCUS);
			drawClipped(graphics, getTitle(), bodyX, 11, bodyWidth, TEXT);
			drawClipped(graphics, label(option), bodyX, 27, bodyWidth, MUTED);
			drawClipped(graphics, tr("custom_id"), bodyX, 40, bodyWidth, TEXT);
			drawClipped(graphics, tr("custom_parameters"), bodyX, 74, bodyWidth, TEXT);
			drawClipped(graphics, tr("custom_registry", matches.size()), bodyX, 108, bodyWidth, MUTED);
			if (matches.isEmpty() && resultCapacity > 0) {
				drawClipped(graphics, tr("custom_no_results"), bodyX + 5, resultsTop + 6, bodyWidth - 10, MUTED);
			}
			if (matches.size() > resultCapacity && resultCapacity > 0) {
				int track = resultCapacity * RESULT_HEIGHT - 3;
				int thumb = Math.max(5, track * resultCapacity / matches.size());
				int top = resultsTop + (track - thumb) * firstResult / (matches.size() - resultCapacity);
				graphics.fill(bodyX + bodyWidth - 3, resultsTop, bodyX + bodyWidth - 1, resultsTop + track, ROW);
				graphics.fill(bodyX + bodyWidth - 3, top, bodyX + bodyWidth - 1, top + thumb, FOCUS);
			}
			Component status = validationError == null ? tr("custom_draft_help") : Component.literal(validationError);
			var lines = font.split(status, bodyWidth);
			for (int i = 0; i < Math.min(2, lines.size()); i++) {
				graphics.drawString(font, lines.get(i), bodyX, resultsBottom + 4 + i * 10, validationError == null ? MUTED : ERROR, false);
			}
			super.render(graphics, mouseX, mouseY, delta);
			if (validationError != null && mouseX >= bodyX && mouseX <= bodyX + bodyWidth
					&& mouseY >= resultsBottom + 4 && mouseY < height - 28) {
				graphics.renderTooltip(font, font.split(status, Math.max(100, Math.min(300, bodyWidth))), mouseX, mouseY);
			}
		}
	}

	private final class ThemedButton extends Button {
		private final boolean left;
		private boolean highlight;
		private boolean primary;
		private boolean dropdownIndicator;
		private ItemStack icon = ItemStack.EMPTY;

		private ThemedButton(int x, int y, int width, Component text, OnPress action, boolean left) {
			super(Button.builder(text, action).bounds(x, y, width, CONTROL_HEIGHT));
			this.left = left;
		}

		@Override
		protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
			int x = getX();
			int y = getY();
			boolean focused = highlight || active && isHoveredOrFocused();
			boolean emphasis = active && primary;
			int fill = emphasis ? FOCUS : focused ? SELECTED : ROW;
			int color = emphasis ? BACKGROUND : active ? TEXT : MUTED;
			graphics.fill(x, y, x + getWidth(), y + getHeight(), focused || emphasis ? FOCUS : EDGE);
			graphics.fill(x + 1, y + 1, x + getWidth() - 1, y + getHeight() - 1, fill);
			int padding = icon.isEmpty() ? 5 : 23;
			if (!icon.isEmpty()) graphics.renderItem(icon, x + 3, y + 2);
			int measured = Math.min(font.width(getMessage()), getWidth() - padding - 5);
			if (dropdownIndicator) {
				drawClipped(graphics, getMessage(), x + padding, y + 6, getWidth() - padding - 13, color);
				int arrowX = x + getWidth() - 10;
				graphics.fill(arrowX, y + 8, arrowX + 5, y + 9, color);
				graphics.fill(arrowX + 1, y + 9, arrowX + 4, y + 10, color);
				graphics.fill(arrowX + 2, y + 10, arrowX + 3, y + 11, color);
				return;
			}
			int offset = left ? padding : Math.max(padding, (getWidth() - measured) / 2);
			drawClipped(graphics, getMessage(), x + offset, y + 6, getWidth() - offset - 4, color);
		}
	}
}
