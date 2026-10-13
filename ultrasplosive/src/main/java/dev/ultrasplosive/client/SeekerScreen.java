package dev.ultrasplosive.client;

import static dev.ultrasplosive.client.PanelArt.BORDER;
import static dev.ultrasplosive.client.PanelArt.drawFrame;
import static dev.ultrasplosive.client.PanelArt.drawLaunchDisc;
import static dev.ultrasplosive.client.PanelArt.drawTitleBar;

import dev.ultrasplosive.block.SeekerBlock;
import dev.ultrasplosive.block.SeekerMode;
import dev.ultrasplosive.block.SeekerTarget;
import dev.ultrasplosive.client.PanelArt.Drip;
import dev.ultrasplosive.network.SeekerPanelPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The Fat Man Seeker's control panel, in the creative bomb's style: what to hunt (players, mobs or both), how to get
 * there (bounce or burrow), and the big red arm button, which only works once a target is ticked. Every
 * change is saved on the block at once; arming closes the panel as the block turns into the live seeker.
 */
public final class SeekerScreen extends Screen {
    private static final int PANEL_W = 312;
    private static final int PANEL_H = 214;
    private static final int COLUMN_W = 94;

    private static final int COLOR_PANEL_LIGHT = 0xFF171D20;
    private static final int COLOR_EDGE = 0xFF2B343A;
    private static final int COLOR_TEXT = 0xFFD2DDCB;
    private static final int COLOR_DIM = 0xFF6F7D74;
    private static final int COLOR_GREEN = 0xFF7CFF3A;
    private static final int COLOR_RED = 0xFFFF3B2F;
    private static final int COLOR_RED_DARK = 0xFF7A1611;

    private final BlockPos pos;
    private final RandomSource random = RandomSource.create();
    private final List<Drip> drips = new ArrayList<>();
    private SeekerTarget target = SeekerTarget.NONE;
    private SeekerMode mode = SeekerMode.BOUNCER;
    private GeigerLoopSound geiger;
    private int ticks;
    private int panelX;
    private int panelY;

    public SeekerScreen(BlockPos pos) {
        super(Component.translatable("screen.ultrasplosive.seeker"));
        this.pos = pos;
    }

    @Override
    protected void init() {
        panelX = (width - PANEL_W) / 2;
        panelY = (height - PANEL_H) / 2;
        BlockState state = blockState();
        if (state != null) {
            target = new SeekerTarget(state.getValue(SeekerBlock.TARGET));
            mode = state.getValue(SeekerBlock.MODE);
        }
        int left = panelX + 18;
        int right = left + COLUMN_W + 8;
        addRenderableWidget(new LampButton(left, panelY + 54, Items.PLAYER_HEAD, () -> target.has(SeekerTarget.PLAYERS),
            "screen.ultrasplosive.seeker.player", () -> update(target.toggled(SeekerTarget.PLAYERS), mode)));
        addRenderableWidget(new LampButton(right, panelY + 54, Items.ZOMBIE_HEAD, () -> target.has(SeekerTarget.MOBS),
            "screen.ultrasplosive.seeker.mob", () -> update(target.toggled(SeekerTarget.MOBS), mode)));
        addRenderableWidget(new LampButton(left, panelY + 98, Items.SLIME_BALL, () -> mode == SeekerMode.BOUNCER,
            "screen.ultrasplosive.seeker.bouncer", () -> update(target, SeekerMode.BOUNCER)));
        addRenderableWidget(new LampButton(right, panelY + 98, Items.IRON_SHOVEL, () -> mode == SeekerMode.BURROWER,
            "screen.ultrasplosive.seeker.burrower", () -> update(target, SeekerMode.BURROWER)));
        addRenderableWidget(new ArmButton(panelX + PANEL_W - 18 - 76, panelY + 54, 76, 112));
        addRenderableWidget(new CloseButton(panelX + PANEL_W - BORDER - 16, panelY + BORDER + 2));
        if (drips.isEmpty()) {
            for (int i = 0; i < 7; i++) {
                drips.add(Drip.spawn(random, PANEL_W));
            }
        }
        if (geiger == null) {
            geiger = new GeigerLoopSound();
            Minecraft.getInstance().getSoundManager().play(geiger);
        }
    }

    @Override
    public void tick() {
        ticks++;
        if (blockState() == null) {
            // The seeker is gone: armed, picked up or destroyed.
            onClose();
            return;
        }
        for (Drip drip : drips) {
            drip.tick(random, PANEL_W, PANEL_H);
        }
    }

    @Override
    public void removed() {
        if (geiger != null) {
            geiger.requestStop();
            geiger = null;
        }
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Nullable
    private BlockState blockState() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return null;
        }
        BlockState state = minecraft.level.getBlockState(pos);
        return state.getBlock() instanceof SeekerBlock ? state : null;
    }

    private void update(SeekerTarget newTarget, SeekerMode newMode) {
        target = newTarget;
        mode = newMode;
        PacketDistributor.sendToServer(new SeekerPanelPayload(pos, target, mode, false));
    }

    private void arm() {
        if (target.isNone()) {
            return;
        }
        PacketDistributor.sendToServer(new SeekerPanelPayload(pos, target, mode, true));
        onClose();
    }

    // --- rendering --------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        int x0 = panelX;
        int y0 = panelY;
        int x1 = panelX + PANEL_W;
        int y1 = panelY + PANEL_H;
        drawFrame(graphics, x0, y0, x1, y1, ticks, partialTick);
        drawTitleBar(graphics, font, Component.translatable("screen.ultrasplosive.seeker.title"), x0, y0, x1);
        graphics.drawString(font, Component.translatable("screen.ultrasplosive.seeker.section_target"), x0 + 18, y0 + 44, COLOR_DIM, false);
        graphics.drawString(font, Component.translatable("screen.ultrasplosive.seeker.section_mode"), x0 + 18, y0 + 88, COLOR_DIM, false);

        // Toxic ooze working its way down from the top edge, behind the controls.
        for (Drip drip : drips) {
            drip.render(graphics, x0, y0 + BORDER);
        }

        super.render(graphics, mouseX, mouseY, partialTick);

        boolean ready = !target.isNone();
        Component status = ready
            ? Component.translatable("screen.ultrasplosive.seeker.ready", targetNames())
            : Component.translatable("screen.ultrasplosive.seeker.no_target");
        graphics.drawString(font, status, x0 + 18, y0 + 136, ready ? COLOR_RED : COLOR_DIM, true);
        graphics.drawString(font, Component.translatable("screen.ultrasplosive.seeker.hint"),
            x0 + 18, y0 + PANEL_H - BORDER - 13, 0xFF3F4A44, false);
    }

    /** The ticked targets as one string, e.g. "PLAYERS + MOBS". */
    private Component targetNames() {
        Component players = Component.translatable("screen.ultrasplosive.seeker.player");
        Component mobs = Component.translatable("screen.ultrasplosive.seeker.mob");
        if (target.has(SeekerTarget.PLAYERS) && target.has(SeekerTarget.MOBS)) {
            return Component.empty().append(players).append(" + ").append(mobs);
        }
        return target.has(SeekerTarget.PLAYERS) ? players : mobs;
    }

    // --- widgets ----------------------------------------------------------------------------------------------

    /**
     * A switch that reads like an indicator lamp, lit while its option is on: a checkbox or a radio button. Each has
     * a picture as well as its label, so the panel works for players who cannot read yet.
     */
    private static final class LampButton extends AbstractButton {
        private final ItemStack icon;
        private final BooleanSupplier on;
        private final String key;
        private final Runnable onPress;

        LampButton(int x, int y, Item icon, BooleanSupplier on, String key, Runnable onPress) {
            super(x, y, COLUMN_W, 20, Component.empty());
            this.icon = new ItemStack(icon);
            this.on = on;
            this.key = key;
            this.onPress = onPress;
        }

        @Override
        public void onPress() {
            onPress.run();
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.LEVER_CLICK, 0.8F, 0.6F));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean lit = on.getAsBoolean();
            int x0 = getX();
            int y0 = getY();
            graphics.fill(x0, y0, x0 + width, y0 + height, isHoveredOrFocused() ? COLOR_PANEL_LIGHT : 0xFF0B0F11);
            graphics.fill(x0, y0, x0 + width, y0 + 1, COLOR_EDGE);
            graphics.fill(x0, y0 + height - 1, x0 + width, y0 + height, COLOR_EDGE);
            graphics.fill(x0 + 6, y0 + 6, x0 + 14, y0 + 14, 0xFF05080A);
            graphics.fill(x0 + 7, y0 + 7, x0 + 13, y0 + 13, lit ? COLOR_GREEN : 0xFF2A3A2E);
            if (lit) {
                graphics.fill(x0 + 8, y0 + 8, x0 + 10, y0 + 10, 0xFFE2FFCF);
            }
            graphics.renderItem(icon, x0 + 18, y0 + 2);
            graphics.drawString(Minecraft.getInstance().font, Component.translatable(key), x0 + 37, y0 + (height - 8) / 2,
                lit ? COLOR_TEXT : COLOR_DIM, true);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** The big red one, drawn exactly as the creative bomb's. It only does anything once a target is ticked. */
    private final class ArmButton extends AbstractButton {
        ArmButton(int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty());
        }

        @Override
        public void onPress() {
            if (!target.isNone()) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.LEVER_CLICK, 1.0F, 0.5F));
            }
            arm();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            drawLaunchDisc(graphics, getX() + width / 2, getY() + height / 2, Math.min(width, height) / 2,
                isHoveredOrFocused(), false, ticks + partialTick);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    private final class CloseButton extends AbstractButton {
        CloseButton(int x, int y) {
            super(x, y, 12, 12, Component.literal("x"));
        }

        @Override
        public void onPress() {
            onClose();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean hot = isHoveredOrFocused();
            graphics.fill(getX(), getY(), getX() + width, getY() + height, hot ? COLOR_RED_DARK : 0xFF0B0F11);
            graphics.drawCenteredString(Minecraft.getInstance().font, "x", getX() + width / 2, getY() + 2, hot ? COLOR_TEXT : COLOR_DIM);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
