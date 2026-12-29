package hu.volf;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;
import java.util.*;

public class VolfClient implements ClientModInitializer {
    private static final String[] NAMES = {"AutoClicker", "AutoCrystal", "StorageESP", "BaseFinder"};
    private static final int[] KEYS = {GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_G, GLFW.GLFW_KEY_J, GLFW.GLFW_KEY_B};
    private static final int BASE_MIN = 10;   // ennyi tároló egy chunkban = bázis
    private static final int RADIUS = 8;      // keresés sugara chunkban

    private final boolean[] on = new boolean[4];
    private final boolean[] wasDown = new boolean[4];
    private final List<BlockPos> storage = new ArrayList<>();
    private final List<BlockPos> bases = new ArrayList<>();
    private final Set<Long> reported = new HashSet<>();
    private int ticks, cooldown;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            storage.clear(); bases.clear(); reported.clear();
            return;
        }
        for (int i = 0; i < KEYS.length; i++) {
            boolean down = mc.screen == null && InputConstants.isKeyDown(mc.getWindow(), KEYS[i]);
            if (down && !wasDown[i]) {
                on[i] = !on[i];
                mc.player.displayClientMessage(Component.literal(NAMES[i] + (on[i] ? " BE" : " KI")), true);
            }
            wasDown[i] = down;
        }
        if (cooldown > 0) cooldown--;
        if (mc.screen == null) {
            if (on[1]) crystal(mc);
            if (on[0]) click(mc);
        }
        if (ticks++ % 20 == 0) scan(mc);
        draw(mc);
    }

    // Lenyomott bal gombnál üt, ha a célkeresztben entitás van és feltöltött a csapás
    private void click(Minecraft mc) {
        if (mc.options.keyAttack.isDown() && mc.hitResult instanceof EntityHitResult hit
                && mc.player.getAttackStrengthScale(0f) >= 1f) {
            mc.gameMode.attack(mc.player, hit.getEntity());
            mc.player.swing(InteractionHand.MAIN_HAND);
        }
    }

    // Lenyomott jobb gombnál: kristályt tesz obsidianra/bedrockra, és kiüti, amire nézel
    private void crystal(Minecraft mc) {
        if (cooldown > 0 || !mc.options.keyUse.isDown() || !mc.player.getMainHandItem().is(Items.END_CRYSTAL)) return;
        if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof EndCrystal) {
            mc.gameMode.attack(mc.player, hit.getEntity());
            mc.player.swing(InteractionHand.MAIN_HAND);
            cooldown = 2;
        } else if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            var state = mc.level.getBlockState(hit.getBlockPos());
            if (state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK)) {
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
                mc.player.swing(InteractionHand.MAIN_HAND);
                cooldown = 2;
            }
        }
    }

    private void scan(Minecraft mc) {
        storage.clear(); bases.clear();
        if (!on[2] && !on[3]) return;
        var center = mc.player.chunkPosition();
        for (int x = center.x - RADIUS; x <= center.x + RADIUS; x++) {
            for (int z = center.z - RADIUS; z <= center.z + RADIUS; z++) {
                if (!(mc.level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) instanceof LevelChunk chunk)) continue;
                int count = 0;
                BlockPos first = null;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity
                            || be instanceof ShulkerBoxBlockEntity || be instanceof EnderChestBlockEntity
                            || be instanceof HopperBlockEntity || be instanceof AbstractFurnaceBlockEntity) {
                        count++;
                        first = be.getBlockPos();
                        if (on[2]) storage.add(first);
                    }
                }
                if (on[3] && count >= BASE_MIN) {
                    bases.add(first);
                    long key = ((long) x << 32) ^ (z & 0xffffffffL);
                    if (reported.add(key)) {
                        mc.player.displayClientMessage(Component.literal(
                            "Lehetséges bázis: " + first.toShortString() + " (" + count + " tároló)"), false);
                    }
                }
            }
        }
    }

    private void draw(Minecraft mc) {
        if (storage.isEmpty() && bases.isEmpty()) return;
        try (var ignored = mc.collectPerTickGizmos()) {
            for (BlockPos p : storage) Gizmos.cuboid(p, GizmoStyle.stroke(0xFFFFAA00)).setAlwaysOnTop();
            for (BlockPos p : bases) Gizmos.cuboid(p, 0.5f, GizmoStyle.stroke(0xFFFF0000)).setAlwaysOnTop();
        }
    }
}
