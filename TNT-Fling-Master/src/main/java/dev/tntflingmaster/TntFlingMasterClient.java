package dev.tntflingmaster;

import java.util.List;
import java.util.Locale;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.lwjgl.glfw.GLFW;

public final class TntFlingMasterClient implements ClientModInitializer {
    private static final double GRAVITY = 0.04;
    private static final double AIR_DRAG = 0.98;
    private static final int TARGET_LEAD_TICKS = 10;
    private static final KeyMapping.Category KEY_CATEGORY = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath("tntflingmaster", "main")
    );

    private static KeyMapping selectTntKey;
    private static KeyMapping selectTargetKey;
    private static PrimedTnt selectedTnt;
    private static LivingEntity selectedTarget;
    private static FlightEstimate lastFlightEstimate;
    private static int predictionRefreshTicks;

    private record FlightEstimate(Vec3 position, int ticks, boolean collided) {
    }

    @Override
    public void onInitializeClient() {
        selectTntKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.tntflingmaster.select_tnt",
                GLFW.GLFW_KEY_G,
                KEY_CATEGORY
        ));
        selectTargetKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.tntflingmaster.select_target",
                GLFW.GLFW_KEY_H,
                KEY_CATEGORY
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (selectTntKey.consumeClick()) {
                selectTnt(client);
            }
            while (selectTargetKey.consumeClick()) {
                selectTarget(client);
            }
            showGuidance(client);
        });
    }

    private static void selectTnt(Minecraft client) {
        if (client.player == null || client.level == null) {
            return;
        }
        Entity hit = getCrosshairEntity(client);
        if (hit instanceof PrimedTnt tnt) {
            selectedTnt = tnt;
            lastFlightEstimate = null;
            predictionRefreshTicks = 0;
            client.player.sendOverlayMessage(
                    Component.literal("TNT FLING MASTER: TNT selected. Aim and cast manually.")
            );
        } else {
            selectedTnt = null;
            lastFlightEstimate = null;
            predictionRefreshTicks = 0;
            client.player.sendOverlayMessage(
                    Component.literal("TNT FLING MASTER: Point at lit TNT and press G.")
            );
        }
    }

    private static void selectTarget(Minecraft client) {
        if (client.player == null || client.level == null) {
            return;
        }
        Entity hit = getCrosshairEntity(client);
        if (hit instanceof LivingEntity living && living != client.player) {
            selectedTarget = living;
            client.player.sendOverlayMessage(
                    Component.literal("TNT FLING MASTER: Target selected. Aim and reel manually.")
            );
        } else {
            selectedTarget = null;
            client.player.sendOverlayMessage(
                    Component.literal("TNT FLING MASTER: Point at a player or mob and press H.")
            );
        }
    }

    private static Entity getCrosshairEntity(Minecraft client) {
        if (client.hitResult instanceof EntityHitResult entityHit
                && entityHit.getType() == HitResult.Type.ENTITY) {
            return entityHit.getEntity();
        }
        return null;
    }

    private static void showGuidance(Minecraft client) {
        if (client.player == null || client.level == null) {
            selectedTnt = null;
            selectedTarget = null;
            lastFlightEstimate = null;
            return;
        }
        if (selectedTnt != null && (!selectedTnt.isAlive() || selectedTnt.level() != client.level)) {
            selectedTnt = null;
            lastFlightEstimate = null;
        }
        if (selectedTarget != null && (!selectedTarget.isAlive() || selectedTarget.level() != client.level)) {
            selectedTarget = null;
        }

        if (selectedTnt != null) {
            if (lastFlightEstimate == null || predictionRefreshTicks <= 0) {
                lastFlightEstimate = predictFlight(selectedTnt, client);
                predictionRefreshTicks = 4;
            } else {
                predictionRefreshTicks--;
            }
            FlightEstimate estimate = lastFlightEstimate;
            Vec3 predicted = estimate.position();
            int fuse = selectedTnt.getFuse();
            String message = String.format(
                    Locale.ROOT,
                    "Fuse %d | %s in %dt at %.1f, %.1f, %.1f | %s",
                    fuse,
                    estimate.collided() ? "first collision" : "fuse estimate",
                    estimate.ticks(),
                    predicted.x,
                    predicted.y,
                    predicted.z,
                    aimCorrection(client, selectedTnt)
            );
            if (selectedTarget != null) {
                message += " | " + selectedTarget.getName().getString()
                        + " " + String.format(Locale.ROOT, "%.1fm", client.player.distanceTo(selectedTarget))
                        + " 0.5s lead " + leadCorrection(client, selectedTarget);
            } else {
                message += " | look at a target and press H";
            }
            client.player.sendOverlayMessage(Component.literal(message));
        } else if (selectedTarget != null) {
            String message = selectedTarget.getName().getString()
                    + " " + String.format(Locale.ROOT, "%.1fm", client.player.distanceTo(selectedTarget))
                    + " | " + aimCorrection(client, selectedTarget);
            message += " | +0.5s lead " + leadCorrection(client, selectedTarget);
            client.player.sendOverlayMessage(Component.literal(message));
        }
    }

    private static String aimCorrection(Minecraft client, Entity entity) {
        return angleCorrection(client, entity.getBoundingBox().getCenter());
    }

    private static String leadCorrection(Minecraft client, LivingEntity target) {
        Vec3 predictedCenter = target.getBoundingBox().getCenter()
                .add(target.getDeltaMovement().scale(TARGET_LEAD_TICKS));
        return angleCorrection(client, predictedCenter);
    }

    private static String angleCorrection(Minecraft client, Vec3 targetPosition) {
        Vec3 direction = targetPosition.subtract(client.player.getEyePosition());
        double horizontalDistance = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float desiredYaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
        float desiredPitch = (float) -Math.toDegrees(Math.atan2(direction.y, horizontalDistance));
        float yawDelta = wrapDegrees(desiredYaw - client.player.getYRot());
        float pitchDelta = desiredPitch - client.player.getXRot();
        return String.format(Locale.ROOT, "Δyaw %+.1f° Δpitch %+.1f°", yawDelta, pitchDelta);
    }

    private static float wrapDegrees(float degrees) {
        float wrapped = degrees % 360.0F;
        if (wrapped >= 180.0F) {
            wrapped -= 360.0F;
        } else if (wrapped < -180.0F) {
            wrapped += 360.0F;
        }
        return wrapped;
    }

    private static FlightEstimate predictFlight(PrimedTnt tnt, Minecraft client) {
        int ticks = Math.max(0, Math.min(tnt.getFuse(), 80));
        Vec3 position = tnt.position();
        Vec3 velocity = tnt.getDeltaMovement();
        AABB bounds = tnt.getBoundingBox();
        for (int tick = 0; tick < ticks; tick++) {
            Vec3 movement = new Vec3(velocity.x, velocity.y - GRAVITY, velocity.z);
            List<VoxelShape> colliders = Entity.collectAllColliders(
                    tnt,
                    client.level,
                    bounds.expandTowards(movement).inflate(1.0E-7)
            );
            Vec3 actualMovement = Entity.collideBoundingBox(
                    tnt,
                    movement,
                    bounds,
                    client.level,
                    colliders
            );
            position = position.add(actualMovement);
            bounds = bounds.move(actualMovement);

            boolean collided = Math.abs(actualMovement.x - movement.x) > 1.0E-7
                    || Math.abs(actualMovement.y - movement.y) > 1.0E-7
                    || Math.abs(actualMovement.z - movement.z) > 1.0E-7;
            if (collided) {
                return new FlightEstimate(position, tick + 1, true);
            }

            velocity = movement.scale(AIR_DRAG);
        }
        return new FlightEstimate(position, ticks, false);
    }
}
