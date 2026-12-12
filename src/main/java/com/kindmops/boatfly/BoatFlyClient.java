package com.kindmops.boatfly;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

public final class BoatFlyClient implements ClientModInitializer {

    // toggle state, read by BoatEntityMixin below
    public static volatile boolean enabled = false;

    // vertical speed cap — stay under naive vehicle max-speed checks
    public static final double ascend_speed = 0.28;
    public static final double descend_speed = 0.28;

    private static KeyBinding toggle_key;

    @Override
    public void onInitializeClient() {
        // registered via KeyBindingHelper -> shows up in Options > Controls, rebindable, no code change needed
        toggle_key = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.boatfly.toggle",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_R,
                "key.categories.boatfly"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggle_key.wasPressed()) {
                enabled = !enabled;
                if (client.player != null) {
                    client.player.sendMessage(Text.literal("[boatfly] " + (enabled ? "ON" : "OFF")), true);
                }
            }
        });
    }

    // called from BoatEntityMixin every boat tick on the client that owns the boat
    public static Vec3d apply_fly(BoatEntity boat, Vec3d current_velocity) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return current_velocity;

        double vy;
        if (client.options.jumpKey.isPressed()) {
            vy = ascend_speed;
        } else if (client.options.sneakKey.isPressed()) {
            vy = -descend_speed;
        } else {
            vy = 0.0; // hover, no gravity pull while toggled on
        }
        return new Vec3d(current_velocity.x, vy, current_velocity.z);
    }
}

@Mixin(BoatEntity.class)
abstract class BoatEntityMixin {

    // only fires for the boat the local client renders/simulates;
    // server receives this as ordinary vehicle movement, no packet touched
    @Inject(method = "tick", at = @At("TAIL"))
    private void boatfly$override_velocity(CallbackInfo ci) {
        BoatEntity self = (BoatEntity) (Object) this;
        World world = self.getWorld();
        if (!world.isClient) return;
        if (!BoatFlyClient.enabled) return;
        if (self.getControllingPassenger() == null) return;
        if (self.getControllingPassenger() != MinecraftClient.getInstance().player) return;

        Vec3d current = self.getVelocity();
        Vec3d overridden = BoatFlyClient.apply_fly(self, current);
        self.setVelocity(overridden);
        self.velocityDirty = true;
    }
}
