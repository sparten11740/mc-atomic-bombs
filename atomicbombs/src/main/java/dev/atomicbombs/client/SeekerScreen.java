package dev.atomicbombs.client;

import static dev.atomicbombs.client.PanelArt.COLOR_DIM;
import static dev.atomicbombs.client.PanelArt.COLOR_RED;

import dev.atomicbombs.block.SeekerBlock;
import dev.atomicbombs.block.SeekerMode;
import dev.atomicbombs.block.SeekerTarget;
import dev.atomicbombs.client.PanelArt.LampButton;
import dev.atomicbombs.client.PanelArt.LaunchButton;
import dev.atomicbombs.network.PanelAction;
import dev.atomicbombs.network.SeekerPanelPayload;
import dev.atomicbombs.platform.ClientPlatform;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Fat Man Seeker's control panel, in the creative bomb's style: what to hunt (players, mobs or both), how to get
 * there (bounce or burrow), and the big red arm button, which only works once a target is ticked. Every change is
 * saved on the block at once; arming closes the panel as the block turns into the live seeker. Each option has a
 * picture as well as its label, so the panel works for players who cannot read yet.
 */
public final class SeekerScreen extends PanelScreen {
    /** The width of each of the panel's two columns of lamps. */
    private static final int COLUMN_W = 94;

    /** The seeker block's position. */
    private final BlockPos anchor;
    /** What it hunts, as the panel shows it; read from the block when the panel opens. */
    private SeekerTarget target = SeekerTarget.NONE;
    /** How it moves, as the panel shows it. */
    private SeekerMode mode = SeekerMode.BOUNCER;
    /** Whether it self-destructs after a minute, as the panel shows it. */
    private boolean selfDestruct = true;

    /** The panel for the seeker block at a position. */
    public SeekerScreen(BlockPos anchor) {
        super(Component.translatable("screen.atomicbombs.seeker"), 7, true);
        this.anchor = anchor;
    }

    @Override
    protected Component panelTitle() {
        return Component.translatable("screen.atomicbombs.seeker.title");
    }

    @Override
    protected void addControls() {
        BlockState state = blockState();
        if (state != null) {
            target = new SeekerTarget(state.getValue(SeekerBlock.TARGET));
            mode = state.getValue(SeekerBlock.MODE);
            selfDestruct = state.getValue(SeekerBlock.SELF_DESTRUCT);
        }
        int left = panelX + 18;
        int right = left + COLUMN_W + 8;
        addLamp(left, 54, COLUMN_W, Items.PLAYER_HEAD, () -> target.has(SeekerTarget.PLAYERS), "screen.atomicbombs.seeker.player",
            () -> update(target.toggled(SeekerTarget.PLAYERS), mode, selfDestruct));
        addLamp(right, 54, COLUMN_W, Items.ZOMBIE_HEAD, () -> target.has(SeekerTarget.MOBS), "screen.atomicbombs.seeker.mob",
            () -> update(target.toggled(SeekerTarget.MOBS), mode, selfDestruct));
        addLamp(left, 98, COLUMN_W, Items.SLIME_BALL, () -> mode == SeekerMode.BOUNCER, "screen.atomicbombs.seeker.bouncer",
            () -> update(target, SeekerMode.BOUNCER, selfDestruct));
        addLamp(right, 98, COLUMN_W, Items.IRON_SHOVEL, () -> mode == SeekerMode.BURROWER, "screen.atomicbombs.seeker.burrower",
            () -> update(target, SeekerMode.BURROWER, selfDestruct));
        addLamp(left, 126, COLUMN_W * 2 + 8, Items.CLOCK, () -> selfDestruct, "screen.atomicbombs.seeker.self_destruct",
            () -> update(target, mode, !selfDestruct));
        // A seeker is never armed on its block: armed, it leaves it to hunt.
        addRenderableWidget(new LaunchButton(panelX + PANEL_W - 18 - 76, panelY + 54, 76, 112, () -> false, this::arm, () -> { },
            () -> ticks));
    }

    /** A lamp with a picture, at x and top below the panel's top edge, labelled with the text under key. */
    private void addLamp(int x, int top, int width, Item icon, BooleanSupplier on, String key, Runnable onPress) {
        addRenderableWidget(new LampButton(x, panelY + top, width, icon, on, () -> Component.translatable(key), onPress));
    }

    /** The seeker is gone: armed, picked up or destroyed. */
    @Override
    protected boolean bombPresent() {
        return blockState() != null;
    }

    /** The seeker block's state, or null once it is gone. */
    @Nullable
    private BlockState blockState() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return null;
        }
        BlockState state = minecraft.level.getBlockState(anchor);
        return state.getBlock() instanceof SeekerBlock ? state : null;
    }

    /** Shows the new choices and saves them on the block at once. */
    private void update(SeekerTarget newTarget, SeekerMode newMode, boolean newSelfDestruct) {
        target = newTarget;
        mode = newMode;
        selfDestruct = newSelfDestruct;
        ClientPlatform.sendToServer(new SeekerPanelPayload(anchor, target, mode, selfDestruct, PanelAction.SAVE));
    }

    /** Sends it hunting and closes the panel, if a target is ticked; whether it did. */
    private boolean arm() {
        if (target.isNone()) {
            return false;
        }
        ClientPlatform.sendToServer(new SeekerPanelPayload(anchor, target, mode, selfDestruct, PanelAction.ARM));
        onClose();
        return true;
    }

    @Override
    protected void renderLabels(GuiGraphics graphics) {
        graphics.drawString(font, Component.translatable("screen.atomicbombs.seeker.section_target"), panelX + 18, panelY + 44, COLOR_DIM, false);
        graphics.drawString(font, Component.translatable("screen.atomicbombs.seeker.section_mode"), panelX + 18, panelY + 88, COLOR_DIM, false);
    }

    @Override
    protected void renderOverlay(GuiGraphics graphics) {
        boolean ready = !target.isNone();
        Component status = ready
            ? Component.translatable("screen.atomicbombs.seeker.ready", targetNames())
            : Component.translatable("screen.atomicbombs.seeker.no_target");
        graphics.drawString(font, status, panelX + 18, panelY + 158, ready ? COLOR_RED : COLOR_DIM, true);
        drawHint(graphics, Component.translatable(selfDestruct ? "screen.atomicbombs.seeker.hint" : "screen.atomicbombs.seeker.hint_forever"));
    }

    /** The ticked targets as one string, e.g. "PLAYERS + MOBS". */
    private Component targetNames() {
        Component players = Component.translatable("screen.atomicbombs.seeker.player");
        Component mobs = Component.translatable("screen.atomicbombs.seeker.mob");
        if (target.has(SeekerTarget.PLAYERS) && target.has(SeekerTarget.MOBS)) {
            return Component.empty().append(players).append(" + ").append(mobs);
        }
        return target.has(SeekerTarget.PLAYERS) ? players : mobs;
    }
}
