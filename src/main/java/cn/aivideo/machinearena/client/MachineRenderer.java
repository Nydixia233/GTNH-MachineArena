package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.MinecraftForgeClient;
import org.lwjgl.opengl.GL11;

import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.AttackShape;
import cn.aivideo.machinearena.CombatEvent;
import cn.aivideo.machinearena.Projectile;
import cn.aivideo.machinearena.Rules;

final class MachineRenderer extends Render {
    private final ArenaClient client;

    MachineRenderer(ArenaClient client) {
        this.client = client;
    }

    @Override
    protected ResourceLocation getEntityTexture(Entity entity) {
        return TextureMap.locationBlocksTexture;
    }

    @Override
    public void doRender(Entity entity, double x, double y, double z, float yaw, float partialTick) {
        if (client.automaticView()) return;
        MachineEntity actor = (MachineEntity) entity;
        if (actor.rules() == Rules.REWORK) {
            // Vanilla already subtracted the viewer and interpolated the two tick endpoints.
            x += actor.renderX(partialTick) - FxGeometry.mix(actor.lastTickPosX, actor.posX, partialTick);
            y += actor.renderY(partialTick) - FxGeometry.mix(actor.lastTickPosY, actor.posY, partialTick);
            z += actor.renderZ(partialTick) - FxGeometry.mix(actor.lastTickPosZ, actor.posZ, partialTick);
            yaw = actor.renderYaw(partialTick);
        }
        draw(actor, x, y, z, yaw, partialTick, MinecraftForgeClient.getRenderPass() == 1, null);
    }

    // Both machines share a projection after terrain and weather. Keep the world camera
    // on the player so the game's culling and player render hooks run in their usual context.
    void broadcast(ArenaCamera camera, MachineEntity left, MachineEntity right, float partial) {
        Minecraft mc = Minecraft.getMinecraft();
        double h = ArenaCamera.TAN_HALF_FOV;
        double w = h * mc.displayWidth / Math.max(1, mc.displayHeight);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT
            | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_TRANSFORM_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_VIEWPORT_BIT);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        double offset = h * camera.verticalShift;
        GL11.glFrustum(-w, w, -h + offset, h + offset, 1, 512);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            GL11.glLoadIdentity();
            GL11.glRotatef(camera.rotationPitch, 1, 0, 0);
            GL11.glRotatef(camera.rotationYaw + 180, 0, 1, 0);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDepthRange(0, 0.25);
            GL11.glColor4f(1, 1, 1, 1);
            project(camera, left, partial, false);
            project(camera, right, partial, false);
            project(camera, left, partial, true);
            project(camera, right, partial, true);
        } finally {
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopAttrib();
        }
    }

    private void project(ArenaCamera camera, MachineEntity actor, float partial, boolean effects) {
        double x = actor.renderX(partial) - camera.posX;
        double y = actor.renderY(partial) - camera.posY;
        double z = actor.renderZ(partial) - camera.posZ;
        float yaw = actor.renderYaw(partial);
        draw(actor, x, y, z, yaw, partial, effects, camera);
    }

    private void draw(MachineEntity actor, double x, double y, double z, float yaw, float partialTick,
                      boolean effects, ArenaCamera camera) {
        MachineModel model = MachineModel.get(actor.kind());
        if (model == null) return;
        int now = actor.value(TIME);
        float combatPartial = actor.combatPartial(partialTick);
        float battleTime = now + combatPartial;
        boolean active = now >= 0 && actor.value(RESULT) == 0;
        Mechanism motor = active && actor.rules() == Rules.REWORK ? new Mechanism(actor, partialTick) : null;
        float bearing = camera == null ? renderManager.playerViewY : camera.rotationYaw;
        float pitch = camera == null ? renderManager.playerViewX : camera.rotationPitch;
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(x, y, z);
            // Both structures must write depth before either fighter draws translucent effects.
            if (!effects) {
                if (actor.value(SIDE) == 1) ArenaFloor.draw(actor, partialTick, camera != null);
                double breakup = actor.destroyed()
                    ? battleTime - actor.value(FINISH) - BattleEffects.BREAK_TICK : -1;
                if (breakup < MachineShell.BREAK_END) {
                    for (Projectile shot : actor.shots()) {
                        if (shot.shape == AttackShape.SLAM && shot.finished < 0) {
                            HammerEffects.drawRam(model, actor, shot, partialTick, battleTime);
                        } else if (shot.slam(actor.kind()) && shot.finished >= 0 && battleTime - shot.finished < 28) {
                            model.debris(FlightEffects.position(actor, shot, shot.travel, partialTick, 0),
                                battleTime - shot.finished, shot.shape == AttackShape.SLAM);
                        }
                    }
                    GL11.glRotatef(-yaw, 0, 1, 0);
                    if (motor != null) {
                        FxGeometry.orient(partialTick, bearing - yaw, pitch);
                        motor.pose();
                    }
                    model.draw(active, partialTick, breakup, motor);
                }
                return;
            }
            FxGeometry.orient(partialTick, bearing, pitch);
            BattleEffects.draw(actor, model.shell, partialTick, motor, bearing, pitch);
            float age = battleTime - actor.value(HIT);
            if (age >= 0 && age < 13 && !Minecraft.getMinecraft().gameSettings.hideGUI) {
                damage(actor, age, Math.sqrt(x * x + y * y + z * z), bearing, pitch);
            }
        } finally {
            GL11.glPopMatrix();
        }
    }

    private void damage(MachineEntity actor, float age, double distance, float bearing, float pitch) {
        Projectile slam = HammerEffects.incoming(actor.rival());
        boolean ram = slam != null && slam.hit && slam.contactTick == actor.value(HIT);
        // Leave the first instant of the slow-motion contact clear, then lift the number above the sparks.
        if (ram && age < 1) return;
        boolean crit = actor.burstCritical();
        int amount = actor.displayedDamage();
        boolean combo = amount > actor.value(DAMAGE);
        String text = "-" + amount;
        FontRenderer font = getFontRendererFromRenderManager();
        float pop = Math.max(0, 1 - age / 4);
        float weight = amount >= 90 ? 0.22f : crit ? 0.13f : 0;
        float scale = (float) Math.max(0.045, distance * 0.0040) * (1 + pop * 0.25f + weight);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        try {
            // Hold the number closer to the top of a leaping machine so it clears the HUD.
            double rise = Math.max(0, actor.posY - actor.value(GROUND));
            double lift = Math.min(1.65, 1 + distance * 0.025) + age * 0.052 - rise * 0.19;
            if (ram) lift += 1.65 + FxGeometry.smooth((age - 1) / 2);
            GL11.glTranslated(0, actor.height + lift, 0);
            GL11.glRotatef(-bearing, 0, 1, 0);
            GL11.glRotatef(pitch, 1, 0, 0);
            GL11.glScalef(-scale, -scale, scale);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            int alpha = Math.min(255, (int) ((13 - age) * 64));
            if (ram) alpha *= FxGeometry.smooth((age - 1) / 0.8);
            int color = crit ? 0xFFCC57 : amount >= 30 ? 0xFF936B : 0xFFFBEA;
            if (alpha > 8) {
                int x = -font.getStringWidth(text) / 2;
                int edge = alpha << 24 | 0x14111B;
                font.drawString(text, x - 1, 0, edge);
                font.drawString(text, x + 1, 0, edge);
                font.drawString(text, x, -1, edge);
                font.drawString(text, x, 1, edge);
                font.drawString(text, x, 0, alpha << 24 | color);
                CombatEvent block = actor.latestEvent(11);
                if (block != null && block.saved > 0 && block.tick == actor.value(HIT)) {
                    String saved = "挡 " + block.saved;
                    font.drawStringWithShadow(saved, x + font.getStringWidth(text) + 5, -3,
                        alpha << 24 | block.type.color);
                }
                if (crit || combo) {
                    String label = combo ? "连击" : "暴击";
                    font.drawStringWithShadow(label, x - font.getStringWidth(label) - 3, 0, alpha << 24 | color);
                }
            }
        } finally {
            GL11.glPopAttrib();
        }
    }
}
