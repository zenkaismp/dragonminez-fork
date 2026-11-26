package com.dragonminez.client.gui.character;

import com.dragonminez.Reference;
import com.dragonminez.client.gui.buttons.CustomTextureButton;
import com.dragonminez.client.gui.buttons.TexturedTextButton;
import com.dragonminez.client.gui.character.util.ScaledScreen;
import com.dragonminez.client.render.camera.TechniquePreviewCamera;
import com.dragonminez.client.render.effects.StrikePreview;
import com.dragonminez.client.util.TextUtil;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.C2S.RequestCustomStrikeRulesC2S;
import com.dragonminez.common.stats.techniques.CustomStrikeRules;
import com.dragonminez.common.stats.techniques.CustomStrikes;
import net.minecraft.client.gui.GuiGraphics;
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
 * Zenkai: criador de strikes, passo 1 de 2. Monta a sequencia (de 2 a 6 golpes) e a finalizacao, com a previa do
 * proprio jogador ao lado (mesmo painel e mesma camera do criador de ki).
 */
@OnlyIn(Dist.CLIENT)
public class StrikeStyleScreen extends ScaledScreen {
	private static final ResourceLocation MENU_BIG = new ResourceLocation(Reference.MOD_ID, "textures/gui/menu/menubig.png");
	private static final ResourceLocation BUTTONS_TEXTURE = new ResourceLocation(Reference.MOD_ID, "textures/gui/buttons/characterbuttons.png");
	private static final NumberFormat COST_FORMAT = NumberFormat.getIntegerInstance(new Locale("es", "ES"));

	private static final int PANEL_W = 141;
	private static final int PANEL_H = 213;
	private static final int MARGIN = 16;
	private static final int BUTTON_W = 74;
	private static final int BUTTON_H = 20;
	private static final int BUTTON_GAP = 4;

	private static final int PLATE_Y = 10;
	private static final int COUNT_ROW_Y = 36;
	private static final int MOVES_Y = 51;
	private static final int MOVE_STEP = 15;
	private static final int FINISHER_LABEL_Y = 143;
	private static final int FINISHER_ROW_Y = 155;
	private static final int DURATION_Y = 172;
	private static final int COOLDOWN_Y = 183;
	private static final int COST_Y = 194;

	private static final float ORBIT_SENSITIVITY = 0.45F;
	private static final float SLIDE_TAU = 0.06F;
	private static final int GOLD = 0xFFFFD700;
	private static final int MUTED = 0xFFCCCCCC;
	private static final int INFO = 0xFFAACCFF;
	private static final int DENIED = 0xFFFF6B6B;

	private final Screen parent;
	private final StrikeDraft draft;

	private float panelX = -PANEL_W - MARGIN;
	private int panelY;
	private boolean orbiting;
	private int seenRulesRevision;

	private CustomTextureButton countLeft;
	private CustomTextureButton countRight;
	private final CustomTextureButton[] moveLeft = new CustomTextureButton[CustomStrikes.MAX_MOVES];
	private final CustomTextureButton[] moveRight = new CustomTextureButton[CustomStrikes.MAX_MOVES];
	private CustomTextureButton finisherLeft;
	private CustomTextureButton finisherRight;
	private TexturedTextButton cancelButton;
	private TexturedTextButton continueButton;

	/** Vindo do menu de tecnicas: rascunho novo e as regras de agora do servidor (limite do VIP, preco). */
	public StrikeStyleScreen(Screen parent) {
		this(parent, StrikeDraft.create());
		NetworkHandler.sendToServer(new RequestCustomStrikeRulesC2S());
	}

	public StrikeStyleScreen(Screen parent, StrikeDraft draft) {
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

		this.countLeft = createArrowButton(true, btn -> changeCount(-1));
		this.countRight = createArrowButton(false, btn -> changeCount(1));
		addRenderableWidget(this.countLeft);
		addRenderableWidget(this.countRight);
		for (int i = 0; i < CustomStrikes.MAX_MOVES; i++) {
			int index = i;
			this.moveLeft[i] = createArrowButton(true, btn -> cycleMove(index, -1));
			this.moveRight[i] = createArrowButton(false, btn -> cycleMove(index, 1));
			addRenderableWidget(this.moveLeft[i]);
			addRenderableWidget(this.moveRight[i]);
		}
		this.finisherLeft = createArrowButton(true, btn -> cycleFinisher(-1));
		this.finisherRight = createArrowButton(false, btn -> cycleFinisher(1));
		addRenderableWidget(this.finisherLeft);
		addRenderableWidget(this.finisherRight);

		this.cancelButton = createButton(tr("gui.dragonminez.hair_editor.cancel"), btn -> onClose());
		this.continueButton = createButton(tr("gui.dragonminez.skills.creator.continue"), btn -> openDetails());
		addRenderableWidget(this.cancelButton);
		addRenderableWidget(this.continueButton);

		layoutWidgets();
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
		int buttonsX = (PANEL_W - (BUTTON_W * 2 + BUTTON_GAP)) / 2;
		int buttonsY = this.panelY + PANEL_H + 6;

		this.countLeft.setY(this.panelY + COUNT_ROW_Y - 2);
		this.countRight.setY(this.panelY + COUNT_ROW_Y - 2);
		slideX(this.countLeft, 10, this.panelX);
		slideX(this.countRight, PANEL_W - 20, this.panelX);
		for (int i = 0; i < CustomStrikes.MAX_MOVES; i++) {
			boolean shown = i < draft.moveCount();
			int y = this.panelY + MOVES_Y + i * MOVE_STEP - 2;
			this.moveLeft[i].setY(y);
			this.moveRight[i].setY(y);
			this.moveLeft[i].visible = shown;
			this.moveLeft[i].active = shown;
			this.moveRight[i].visible = shown;
			this.moveRight[i].active = shown;
			slideX(this.moveLeft[i], 10, this.panelX);
			slideX(this.moveRight[i], PANEL_W - 20, this.panelX);
		}
		this.finisherLeft.setY(this.panelY + FINISHER_ROW_Y - 2);
		this.finisherRight.setY(this.panelY + FINISHER_ROW_Y - 2);
		slideX(this.finisherLeft, 10, this.panelX);
		slideX(this.finisherRight, PANEL_W - 20, this.panelX);

		this.cancelButton.setY(buttonsY);
		this.continueButton.setY(buttonsY);
		slideX(this.cancelButton, buttonsX, this.panelX);
		slideX(this.continueButton, buttonsX + BUTTON_W + BUTTON_GAP, this.panelX);
	}

	private void changeCount(int direction) {
		draft.changeMoveCount(direction);
		showPreview();
	}

	private void cycleMove(int index, int direction) {
		draft.cycleMove(index, direction);
		showPreview();
	}

	private void cycleFinisher(int direction) {
		draft.cycleFinisher(direction);
		showPreview();
	}

	private void showPreview() {
		StrikePreview.show(draft.getMoves(), draft.getFinisher(), draft.getColorPrimary(), draft.getColorSecondary(), draft.getSequenceRevision());
	}

	private void openDetails() {
		if (this.minecraft != null) this.minecraft.setScreen(new StrikeDetailsScreen(this.parent, this.draft));
	}

	@Override
	public void tick() {
		super.tick();
		// As regras do servidor chegaram ou mudaram com a tela aberta: refaz as contas.
		if (this.seenRulesRevision != CustomStrikeRules.revision()) {
			this.seenRulesRevision = CustomStrikeRules.revision();
			draft.fitRules();
			draft.recompute();
			showPreview();
		}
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
		TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr("gui.dragonminez.skills.creator.step", 1, 2), centerX, 19, MUTED);
		if (!CustomStrikeRules.enabled()) {
			TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr("gui.dragonminez.strike_creator.disabled"), centerX, 30, DENIED);
		}
		TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr("gui.dragonminez.skills.creator.camera_hint"), centerX, getUiHeight() - 14, MUTED);

		graphics.pose().pushPose();
		graphics.pose().translate(this.panelX, 0.0f, 0.0f);
		renderPanel(graphics);
		graphics.pose().popPose();

		super.render(graphics, uiMouseX, uiMouseY, partialTick);
		endUiScale(graphics);
	}

	// Como no criador de ki: sem escurecer o mundo, para a previa aparecer limpa.
	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
	}

	private void renderPanel(GuiGraphics graphics) {
		int cx = PANEL_W / 2;
		blit(graphics, MENU_BIG, 0, this.panelY, 0, 0, PANEL_W, PANEL_H);
		blit(graphics, MENU_BIG, 17, this.panelY + PLATE_Y, 142, 22, 107, 21);
		TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr("gui.dragonminez.strike_creator.combo"), cx, this.panelY + PLATE_Y + 6, GOLD);

		TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr("gui.dragonminez.strike_creator.moves", draft.moveCount()),
				cx, this.panelY + COUNT_ROW_Y, GOLD);
		for (int i = 0; i < draft.moveCount(); i++) {
			CustomStrikes.Move move = draft.getMove(i);
			MutableComponent line = txt((i + 1) + ". ").append(tr(move.translationKey()));
			TextUtil.drawCenteredStringWithBorder(graphics, this.font, line, cx, this.panelY + MOVES_Y + i * MOVE_STEP, 0xFFFFFFFF);
		}

		TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr("gui.dragonminez.strike_creator.finisher"), cx, this.panelY + FINISHER_LABEL_Y, GOLD);
		TextUtil.drawCenteredStringWithBorder(graphics, this.font, tr(draft.getFinisher().translationKey()), cx, this.panelY + FINISHER_ROW_Y, 0xFFFFFFFF);

		TextUtil.drawCenteredStringWithBorder(graphics, this.font,
				tr("gui.dragonminez.strike_creator.duration").append(": ").append(txt(String.format(Locale.ROOT, "%.2fs", draft.getDurationTicks() / 20.0f))),
				cx, this.panelY + DURATION_Y, INFO);
		TextUtil.drawCenteredStringWithBorder(graphics, this.font,
				tr("gui.dragonminez.technique.cooldown").append(": ").append(txt(String.format(Locale.ROOT, "%.1fs", draft.getCooldownTicks() / 20.0f))),
				cx, this.panelY + COOLDOWN_Y, INFO);
		TextUtil.drawCenteredStringWithBorder(graphics, this.font,
				tr("gui.dragonminez.skills.creator.tp_cost_label").append(" ").append(txt(COST_FORMAT.format(draft.getTpCost()))),
				cx, this.panelY + COST_Y, draft.canAfford() ? MUTED : DENIED);
	}

	private boolean isOverPanel(double uiMouseX, double uiMouseY) {
		double localX = uiMouseX - this.panelX;
		return localX >= 0 && localX < PANEL_W && uiMouseY >= this.panelY && uiMouseY < this.panelY + PANEL_H + 6 + BUTTON_H;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (super.mouseClicked(mouseX, mouseY, button)) return true;
		setFocused(null);
		if (isOverPanel(toUiX(mouseX), toUiY(mouseY))) return false;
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
			openDetails();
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
