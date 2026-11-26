package com.dragonminez.client.gui.character;

import com.dragonminez.Reference;
import com.dragonminez.client.gui.buttons.ColorSlider;
import com.dragonminez.client.gui.buttons.CustomTextureButton;
import com.dragonminez.client.gui.buttons.TexturedTextButton;
import com.dragonminez.client.gui.character.util.ScaledScreen;
import com.dragonminez.client.gui.hud.HudRender;
import com.dragonminez.client.render.camera.TechniquePreviewCamera;
import com.dragonminez.client.render.effects.StrikePreview;
import com.dragonminez.client.util.ColorUtils;
import com.dragonminez.client.util.TextUtil;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.stats.techniques.CustomStrikeRules;
import com.dragonminez.common.stats.techniques.CustomStrikes;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Zenkai: criador de strikes, passo 2 de 2. Nome, dano (de 100% ao teto do servidor) e as duas cores do impacto, com a
 * previa ao lado. O Criar manda so a receita; o servidor confere, cobra o TP e responde ({@link #onServerResult}).
 */
@OnlyIn(Dist.CLIENT)
public class StrikeDetailsScreen extends ScaledScreen {
	private static final ResourceLocation MENU_BIG = new ResourceLocation(Reference.MOD_ID, "textures/gui/menu/menubig.png");
	private static final ResourceLocation BUTTONS_TEXTURE = new ResourceLocation(Reference.MOD_ID, "textures/gui/buttons/characterbuttons.png");
	private static final NumberFormat COST_FORMAT = NumberFormat.getIntegerInstance(new Locale("es", "ES"));

	private static final int PANEL_W = 141;
	private static final int PANEL_H = 213;
	private static final int MARGIN = 16;
	private static final int BUTTON_W = 74;
	private static final int BUTTON_H = 20;
	private static final int BUTTON_GAP = 4;
	private static final int SLIDER_W = 111;
	private static final int SWATCH = 14;
	private static final int[] SWATCH_CENTERS = {46, 94};

	private static final int PLATE_Y = 10;
	private static final int NAME_LABEL_Y = 36;
	private static final int NAME_FIELD_Y = 46;
	private static final int DAMAGE_ROW_Y = 64;
	private static final int COLORS_LABEL_Y = 81;
	private static final int SWATCH_Y = 92;
	private static final int SWATCH_LABEL_Y = 109;
	private static final int HUE_Y = 121;
	private static final int SATURATION_Y = 134;
	private static final int VALUE_Y = 147;
	private static final int HEX_Y = 160;
	private static final int KI_COST_Y = 177;
	private static final int COOLDOWN_Y = 187;
	private static final int COST_Y = 197;

	private static final int HOLD_DELAY = 5;
	private static final int HOLD_INTERVAL = 2;
	private static final int WAIT_TIMEOUT_TICKS = 100;
	private static final float ORBIT_SENSITIVITY = 0.45F;
	private static final float SLIDE_TAU = 0.06F;
	private static final int GOLD = 0xFFFFD700;
	private static final int ACCENT = 0xFF7CFDD6;
	private static final int MUTED = 0xFFCCCCCC;
	private static final int INFO = 0xFFAACCFF;
	private static final int DENIED = 0xFFFF6B6B;

	private final Screen parent;
	private final StrikeDraft draft;
	private StrikeDraft.ColorTarget colorTarget = StrikeDraft.ColorTarget.PRIMARY;

	private float panelX = -PANEL_W - MARGIN;
	private int panelY;
	private boolean orbiting;
	private boolean updatingPicker;
	private Runnable heldAdjuster;
	private int holdTicks;
	private boolean waiting;
	private int waitTicks;
	private Component status;
	private int statusColor = MUTED;
	private int seenRulesRevision;

	private EditBox nameField;
	private CustomTextureButton damageLeft;
	private CustomTextureButton damageRight;
	private ColorSlider hueSlider;
	private ColorSlider saturationSlider;
	private ColorSlider valueSlider;
	private EditBox hexField;
	private TexturedTextButton backButton;
	private TexturedTextButton createButton;

	public StrikeDetailsScreen(Screen parent, StrikeDraft draft) {
		super(Component.translatable("gui.dragonminez.strike_creator.title"));
		this.parent = parent;
		this.draft = draft;
	}

	@Override
	protected int getMinGuiHeight() {
		return 300;
	}

	@Override
	protected void init() {
		super.init();
		draft.fitRules();
		draft.recompute();
		this.seenRulesRevision = CustomStrikeRules.revision();
		showPreview();
		LocalPlayer player = this.minecraft != null ? this.minecraft.player : null;
		if (player != null) {
			TechniquePreviewCamera.activate(player.getYRot(), StrikePreview.frameDistance(player), StrikePreview.frameHeight(player), StrikePreview.frameLead(player));
		}

		this.panelY = Math.max(30, (getUiHeight() - (PANEL_H + 6 + BUTTON_H)) / 2);

		this.nameField = new EditBox(this.font, 0, 0, SLIDER_W, 12, tr("gui.dragonminez.strike_creator.name"));
		this.nameField.setMaxLength(CustomStrikes.MAX_NAME_LENGTH);
		this.nameField.setFilter(StrikeDetailsScreen::isAllowedName);
		this.nameField.setValue(draft.getName() != null ? CustomStrikes.sanitizeName(draft.getName()) : "");
		this.nameField.setResponder(this::onNameChanged);
		addRenderableWidget(this.nameField);

		this.damageLeft = createArrowButton(true, btn -> beginHold(() -> adjustDamage(false)));
		this.damageRight = createArrowButton(false, btn -> beginHold(() -> adjustDamage(true)));
		addRenderableWidget(this.damageLeft);
		addRenderableWidget(this.damageRight);

		this.hueSlider = new ColorSlider.Builder()
				.position(0, 0)
				.size(SLIDER_W, 10)
				.range(0, 360)
				.value(0)
				.message(tr("gui.dragonminez.customization.hue"))
				.gradient(ColorSlider.Gradient.HUE)
				.onValueChange(val -> onSlidersChanged())
				.build();
		this.saturationSlider = new ColorSlider.Builder()
				.position(0, 0)
				.size(SLIDER_W, 10)
				.range(100, 0)
				.value(100)
				.message(tr("gui.dragonminez.customization.saturation"))
				.gradient(ColorSlider.Gradient.SATURATION)
				.onValueChange(val -> onSlidersChanged())
				.build();
		this.valueSlider = new ColorSlider.Builder()
				.position(0, 0)
				.size(SLIDER_W, 10)
				.range(100, 0)
				.value(100)
				.message(tr("gui.dragonminez.customization.value"))
				.gradient(ColorSlider.Gradient.VALUE)
				.onValueChange(val -> onSlidersChanged())
				.build();
		this.hexField = new EditBox(this.font, 0, 0, SLIDER_W, 12, tr("gui.dragonminez.common.hex"));
		this.hexField.setMaxLength(7);
		this.hexField.setResponder(this::onHexChanged);
		addRenderableWidget(this.hueSlider);
		addRenderableWidget(this.saturationSlider);
		addRenderableWidget(this.valueSlider);
		addRenderableWidget(this.hexField);

		this.backButton = createButton(tr("gui.dragonminez.skills.creator.back"), btn -> goBack());
		this.createButton = createButton(tr("gui.dragonminez.strike_creator.create"), btn -> create());
		addRenderableWidget(this.backButton);
		addRenderableWidget(this.createButton);

		syncPicker();
		layoutWidgets();
		updateCreateState();
	}

	private static boolean isAllowedName(String value) {
		if (value == null) return true;
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (!Character.isLetterOrDigit(c) && c != ' ' && "-_'!?".indexOf(c) < 0) return false;
		}
		return true;
	}

	private CustomTextureButton createArrowButton(boolean left, CustomTextureButton.OnPress onPress) {
		return new CustomTextureButton.Builder()
				.position(0, 0)
				.size(10, 15)
				.texture(BUTTONS_TEXTURE)
				.textureCoords(left ? 32 : 20, 0, left ? 32 : 20, 14)
				.textureSize(8, 14)
				.message(Component.empty())
				.onPress(onPress)
				.build();
	}

	private TexturedTextButton createButton(MutableComponent message, TexturedTextButton.OnPress onPress) {
		return new TexturedTextButton.Builder()
				.position(0, 0)
				.size(BUTTON_W, BUTTON_H)
				.texture(BUTTONS_TEXTURE)
				.textureCoords(0, 28, 0, 48)
				.textureSize(BUTTON_W, BUTTON_H)
				.message(message)
				.onPress(onPress)
				.build();
	}

	private void layoutWidgets() {
		int sliderX = (PANEL_W - SLIDER_W) / 2;
		int buttonsX = (PANEL_W - (BUTTON_W * 2 + BUTTON_GAP)) / 2;
		int buttonsY = this.panelY + PANEL_H + 6;

		this.nameField.setY(this.panelY + NAME_FIELD_Y);
		this.damageLeft.setY(this.panelY + DAMAGE_ROW_Y - 2);
		this.damageRight.setY(this.panelY + DAMAGE_ROW_Y - 2);
		this.hueSlider.setY(this.panelY + HUE_Y);
		this.saturationSlider.setY(this.panelY + SATURATION_Y);
		this.valueSlider.setY(this.panelY + VALUE_Y);
		this.hexField.setY(this.panelY + HEX_Y);
		this.backButton.setY(buttonsY);
		this.createButton.setY(buttonsY);

		slideX(this.nameField, sliderX, this.panelX);
		slideX(this.damageLeft, 10, this.panelX);
		slideX(this.damageRight, PANEL_W - 20, this.panelX);
		slideX(this.hueSlider, sliderX, this.panelX);
		slideX(this.saturationSlider, sliderX, this.panelX);
		slideX(this.valueSlider, sliderX, this.panelX);
		slideX(this.hexField, sliderX, this.panelX);
		slideX(this.backButton, buttonsX, this.panelX);
		slideX(this.createButton, buttonsX + BUTTON_W + BUTTON_GAP, this.panelX);
	}

	private void showPreview() {
		StrikePreview.show(draft.getMoves(), draft.getFinisher(), draft.getColorPrimary(), draft.getColorSecondary(), draft.getSequenceRevision());
	}

	private void onNameChanged(String value) {
		draft.setName(value);
		clearStatus();
	}

	private void adjustDamage(boolean increase) {
		draft.adjustDamage(increase, hasShiftDown());
		clearStatus();
	}

	private void beginHold(Runnable action) {
		this.heldAdjuster = action;
		this.holdTicks = 0;
		action.run();
	}

	private void selectTarget(StrikeDraft.ColorTarget target) {
		if (this.colorTarget == target) return;
		this.colorTarget = target;
		this.hexField.setFocused(false);
		syncPicker();
	}

	private void syncPicker() {
		int color = draft.getColor(colorTarget);
		float[] hsv = ColorUtils.rgbToHsv((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF);
		this.updatingPicker = true;
		this.hueSlider.setValue(Math.round(hsv[0]));
		this.saturationSlider.setValue(Math.round(hsv[1]));
		this.saturationSlider.setCurrentHue(hsv[0]);
		this.valueSlider.setValue(Math.round(hsv[2]));
		this.valueSlider.setCurrentHue(hsv[0]);
		this.valueSlider.setCurrentSaturation(hsv[1] == 0 ? 100 : hsv[1]);
		this.hexField.setValue(String.format(Locale.ROOT, "#%06X", color));
		this.updatingPicker = false;
	}

	private void onSlidersChanged() {
		if (this.updatingPicker) return;
		float h = this.hueSlider.getValue();
		float s = this.saturationSlider.getValue();
		float v = this.valueSlider.getValue();
		this.saturationSlider.setCurrentHue(h);
		this.valueSlider.setCurrentHue(h);
		this.valueSlider.setCurrentSaturation(s);

		String hex = ColorUtils.hsvToHex(h, s, v);
		if (!this.hexField.isFocused()) {
			this.updatingPicker = true;
			this.hexField.setValue(hex);
			this.updatingPicker = false;
		}
		applyColor(ColorUtils.hexToInt(hex));
	}

	private void onHexChanged(String value) {
		if (this.updatingPicker || value == null) return;
		String hex = value.startsWith("#") ? value : "#" + value;
		if (hex.length() != 7 || !hex.substring(1).matches("[0-9a-fA-F]{6}")) return;

		float[] hsv = ColorUtils.hexToHsv(hex);
		this.updatingPicker = true;
		this.hueSlider.setValue(Math.round(hsv[0]));
		this.saturationSlider.setValue(Math.round(hsv[1]));
		this.saturationSlider.setCurrentHue(hsv[0]);
		this.valueSlider.setValue(Math.round(hsv[2]));
		this.valueSlider.setCurrentHue(hsv[0]);
		this.valueSlider.setCurrentSaturation(hsv[1]);
		this.updatingPicker = false;
		applyColor(ColorUtils.hexToInt(hex));
	}

	private void applyColor(int color) {
		draft.setColor(colorTarget, color);
		showPreview();
	}

	/** Por que o Criar esta travado agora (null quando pode criar). */
	private Component blockReason() {
		if (!CustomStrikeRules.enabled()) return tr("gui.dragonminez.strike_creator.disabled");
		if (!draft.hasValidName()) return tr("gui.dragonminez.strike_creator.name_needed");
		if (draft.isDuplicateName()) return tr("gui.dragonminez.strike_creator.duplicate", draft.resolveName());
		if (draft.atLimit()) {
			return tr("gui.dragonminez.strike_creator.limit", draft.ownedCustomStrikes(), CustomStrikeRules.personalLimit());
		}
		if (!draft.canAfford()) {
			return tr("gui.dragonminez.strike_creator.not_enough_tp",
					COST_FORMAT.format(Math.floor(draft.availableTrainingPoints())), COST_FORMAT.format(draft.getTpCost()));
		}
		return null;
	}

	private void updateCreateState() {
		this.createButton.active = !this.waiting && blockReason() == null;
	}

	private void create() {
		if (this.waiting) return;
		Component reason = blockReason();
		if (reason != null) {
			setStatus(reason, DENIED);
			return;
		}
		NetworkHandler.sendToServer(draft.toPacket());
		this.waiting = true;
		this.waitTicks = 0;
		setStatus(tr("gui.dragonminez.strike_creator.creating"), MUTED);
		updateCreateState();
	}

	/** Resposta do servidor (StrikeCreatorClient). Criado: volta ao menu de tecnicas; recusado: mostra o motivo. */
	public void onServerResult(boolean success, String message) {
		this.waiting = false;
		String text = message != null ? message : "";
		if (success) {
			if (this.minecraft != null && this.minecraft.player != null && !text.isEmpty()) {
				this.minecraft.player.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.GREEN), false);
			}
			if (this.minecraft != null) this.minecraft.setScreen(this.parent);
			return;
		}
		setStatus(text.isEmpty() ? tr("gui.dragonminez.strike_creator.refused") : txt(text), DENIED);
		updateCreateState();
	}

	private void setStatus(Component text, int color) {
		this.status = text;
		this.statusColor = color;
	}

	private void clearStatus() {
		if (!this.waiting) this.status = null;
	}

	private void goBack() {
		if (this.minecraft != null) this.minecraft.setScreen(new StrikeStyleScreen(this.parent, this.draft));
	}

	@Override
	public void tick() {
		super.tick();
		if (this.heldAdjuster != null) {
			this.holdTicks++;
			if (this.holdTicks >= HOLD_DELAY && (this.holdTicks - HOLD_DELAY) % HOLD_INTERVAL == 0) this.heldAdjuster.run();
		}
		// As regras do servidor mudaram com a tela aberta: refaz as contas (teto de dano, recarga, preco).
		if (this.seenRulesRevision != CustomStrikeRules.revision()) {
			this.seenRulesRevision = CustomStrikeRules.revision();
			draft.fitRules();
			draft.recompute();
			showPreview();
		}
		if (this.waiting && ++this.waitTicks >= WAIT_TIMEOUT_TICKS) {
			this.waiting = false;
			setStatus(tr("gui.dragonminez.strike_creator.no_answer"), DENIED);
		}
		updateCreateState();

		LocalPlayer player = this.minecraft != null ? this.minecraft.player : null;
		if (player == null) return;
		TechniquePreviewCamera.frame(StrikePreview.frameDistance(player), StrikePreview.frameHeight(player), StrikePreview.frameLead(player));
		StrikePreview.tick();
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int uiMouseX = (int) Math.round(toUiX(mouseX));
		int uiMouseY = (int) Math.round(toUiY(mouseY));
		beginUiScale(graphics);
		this.panelX += (MARGIN - this.panelX) * frameEase(SLIDE_TAU);
		if (Math.abs(MARGIN - this.panelX) < 0.05f) this.panelX = MARGIN;
		layoutWidgets();

		int centerX = getUiWidth() / 2;
		TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr("gui.dragonminez.strike_creator.title"), centerX, 8, GOLD);
		TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr("gui.dragonminez.skills.creator.step", 2, 2), centerX, 19, MUTED);
		TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr("gui.dragonminez.skills.creator.camera_hint"), centerX, getUiHeight() - 14, MUTED);

		Component line = this.status;
		int lineColor = this.statusColor;
		if (line == null) {
			line = blockReason();
			lineColor = DENIED;
		}
		if (line != null) TextUtil.drawCenteredStringWithBorder(graphics, this.font, line, centerX, getUiHeight() - 28, lineColor);

		graphics.pose().pushPose();
		graphics.pose().translate(this.panelX, 0.0f, 0.0f);
		renderPanel(graphics, uiMouseX - this.panelX, uiMouseY);
		graphics.pose().popPose();

		super.render(graphics, uiMouseX, uiMouseY, partialTick);
		endUiScale(graphics);
	}

	// Como no criador de ki: sem escurecer o mundo, para a previa aparecer limpa.
	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
	}

	private void renderPanel(GuiGraphics graphics, float localMouseX, int uiMouseY) {
		int cx = PANEL_W / 2;
		blit(graphics, MENU_BIG, 0, this.panelY, 0, 0, PANEL_W, PANEL_H);
		blit(graphics, MENU_BIG, 17, this.panelY + PLATE_Y, 142, 22, 107, 21);
		TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr("gui.dragonminez.strike_creator.details"), cx, this.panelY + PLATE_Y + 6, GOLD);

		TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr("gui.dragonminez.strike_creator.name"), cx, this.panelY + NAME_LABEL_Y, GOLD);
		TextUtil.drawCenteredStringWithBorder(graphics, this.font,
				tr("gui.dragonminez.strike_creator.damage", draft.damagePercent() + "%"), cx, this.panelY + DAMAGE_ROW_Y, 0xFFFFFFFF);

		TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr("gui.dragonminez.skills.creator.colors"), cx, this.panelY + COLORS_LABEL_Y, GOLD);
		StrikeDraft.ColorTarget[] targets = StrikeDraft.ColorTarget.values();
		for (int i = 0; i < targets.length; i++) {
			StrikeDraft.ColorTarget target = targets[i];
			int sx = SWATCH_CENTERS[i] - SWATCH / 2;
			int sy = this.panelY + SWATCH_Y;
			boolean selected = target == this.colorTarget;
			boolean hovered = localMouseX >= sx && localMouseX < sx + SWATCH && uiMouseY >= sy && uiMouseY < sy + SWATCH;
			int frame = selected ? ACCENT : hovered ? 0xFFFFFFFF : 0xFF000000;
			HudRender.rect(graphics, sx - 1, sy - 1, SWATCH + 2, SWATCH + 2, frame);
			HudRender.rect(graphics, sx, sy, SWATCH, SWATCH, 0xFF000000 | draft.getColor(target));
			String key = target == StrikeDraft.ColorTarget.PRIMARY
					? "gui.dragonminez.strike_creator.color.primary"
					: "gui.dragonminez.strike_creator.color.secondary";
			TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr(key), SWATCH_CENTERS[i], this.panelY + SWATCH_LABEL_Y, selected ? ACCENT : MUTED);
		}

		TextUtil.drawCenteredStringWithBorder(graphics, this.font,
				tr("gui.dragonminez.strike_creator.ki_cost").append(": ").append(txt(String.format(Locale.ROOT, "%.0f", draft.getKiCost()))),
				cx, this.panelY + KI_COST_Y, INFO);
		TextUtil.drawCenteredStringWithBorder(graphics, this.font,
				tr("gui.dragonminez.technique.cooldown").append(": ").append(txt(String.format(Locale.ROOT, "%.1fs", draft.getCooldownTicks() / 20.0f))),
				cx, this.panelY + COOLDOWN_Y, INFO);
		TextUtil.drawCenteredStringWithBorder(graphics, this.font,
				tr("gui.dragonminez.skills.creator.tp_cost_label").append(" ").append(txt(COST_FORMAT.format(draft.getTpCost()))),
				cx, this.panelY + COST_Y, draft.canAfford() ? MUTED : DENIED);
	}

	private StrikeDraft.ColorTarget swatchAt(double uiMouseX, double uiMouseY) {
		double localX = uiMouseX - this.panelX;
		int sy = this.panelY + SWATCH_Y;
		if (uiMouseY < sy - 1 || uiMouseY >= sy + SWATCH + 1) return null;
		StrikeDraft.ColorTarget[] targets = StrikeDraft.ColorTarget.values();
		for (int i = 0; i < targets.length; i++) {
			int sx = SWATCH_CENTERS[i] - SWATCH / 2;
			if (localX >= sx - 1 && localX < sx + SWATCH + 1) return targets[i];
		}
		return null;
	}

	private boolean isOverPanel(double uiMouseX, double uiMouseY) {
		double localX = uiMouseX - this.panelX;
		return localX >= 0 && localX < PANEL_W && uiMouseY >= this.panelY && uiMouseY < this.panelY + PANEL_H + 6 + BUTTON_H;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (super.mouseClicked(mouseX, mouseY, button)) return true;

		double uiMouseX = toUiX(mouseX);
		double uiMouseY = toUiY(mouseY);
		setFocused(null);
		this.nameField.setFocused(false);
		this.hexField.setFocused(false);

		StrikeDraft.ColorTarget swatch = button == 0 ? swatchAt(uiMouseX, uiMouseY) : null;
		if (swatch != null) {
			selectTarget(swatch);
			return true;
		}
		if (isOverPanel(uiMouseX, uiMouseY)) return false;
		if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT && button != GLFW.GLFW_MOUSE_BUTTON_RIGHT) return false;
		this.orbiting = true;
		return true;
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (this.orbiting) {
			TechniquePreviewCamera.orbit(dragX * ORBIT_SENSITIVITY, dragY * ORBIT_SENSITIVITY);
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		this.orbiting = false;
		this.heldAdjuster = null;
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double delta) {
		if (!isOverPanel(toUiX(mouseX), toUiY(mouseY))) {
			TechniquePreviewCamera.zoom(delta);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, delta);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			onClose();
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			create();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) this.minecraft.setScreen(this.parent);
	}

	@Override
	public void removed() {
		StrikePreview.hide();
		TechniquePreviewCamera.deactivate();
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
