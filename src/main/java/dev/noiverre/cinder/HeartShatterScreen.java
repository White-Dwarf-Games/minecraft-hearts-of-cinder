package dev.noiverre.cinder;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class HeartShatterScreen extends Screen {
    private static final Identifier VANILLA_ICONS = new Identifier("minecraft", "textures/gui/icons.png");
    private static final Identifier CINDER_HEARTS = new Identifier(HeartsOfCinder.MOD_ID, "textures/gui/cinder_hearts.png");

    private static final float CRACK_TIME = 0.25F;
    private static final float SHATTER_TIME = 0.50F;
    private static final float END_TIME = 1.20F;
    private static final float FINAL_FADE_BLACK_START = 0.90F;
    private static final float FINAL_FADE_BLACK_END = 1.50F;
    private static final float FINAL_RESPAWN_REQUEST_TIME = 1.55F;
    private static final float FINAL_MIN_BLACK_HOLD = 1.72F;
    private static final float FINAL_RESPAWN_TIMEOUT = 4.50F;

    private static final int[] SPLIT_X = {4, 5, 4, 5, 4, 5, 4, 4, 5};

    // Opaque pixel masks matching cinder_hearts.png (full 9x9) and icons.png (u=52 inner 7x7).
    private static final boolean[][] CINDER_MASK = parseMask(
            "..##.##..",
            ".#######.",
            "#########",
            "#########",
            "#########",
            ".#######.",
            "..#####..",
            "...###...",
            "....#...."
    );
    private static final boolean[][] VANILLA_FILL_MASK = parseMask(
            ".........",
            "..##.##..",
            ".#######.",
            ".#######.",
            ".#######.",
            "..#####..",
            "...###...",
            "....#....",
            "........."
    );

    private static final List<Patch> CINDER_CHUNKS = collectPatches(CINDER_MASK);
    private static final List<Patch> VANILLA_CHUNKS = collectPatches(VANILLA_FILL_MASK);
    private static final List<Patch> CINDER_PIXELS = collectSinglePixels(CINDER_MASK);
    private static final List<Patch> VANILLA_PIXELS = collectSinglePixels(VANILLA_FILL_MASK);

    private final ClientPlayerEntity deadPlayer;
    private final DeathScreen nextScreen;
    private final boolean isTemporary;
    private final boolean isFinalPermanent;
    private final boolean isHardcore;
    private final ParticleChunk[] chunks;
    private final ParticleChunk[] crumbs;

    private long startNanos = 0L;
    private boolean crackSoundPlayed = false;
    private boolean shatterSoundPlayed = false;
    private boolean respawnRequested = false;
    private boolean finished = false;

    public HeartShatterScreen(ClientPlayerEntity deadPlayer, DeathScreen nextScreen,
                              boolean isTemporary, boolean isFinalPermanent, boolean isHardcore) {
        super(Text.empty());
        this.deadPlayer = deadPlayer;
        this.nextScreen = nextScreen;
        this.isTemporary = isTemporary;
        this.isFinalPermanent = isFinalPermanent;
        this.isHardcore = isHardcore;

        Random random = new Random(System.nanoTime());
        float baseScale = isFinalPermanent ? 9.0F : 8.0F;
        float finalSep = isFinalPermanent ? 0.55F : 0.42F;

        List<Patch> chunkPool = isTemporary ? CINDER_CHUNKS : VANILLA_CHUNKS;
        List<Patch> pixelPool = isTemporary ? CINDER_PIXELS : VANILLA_PIXELS;

        int chunkCount = isFinalPermanent ? 38 : 28;
        int crumbCount = isFinalPermanent ? 34 : 24;

        this.chunks = new ParticleChunk[chunkCount];
        for (int i = 0; i < chunkCount; i++) {
            Patch patch = chunkPool.get(random.nextInt(chunkPool.size()));
            float patchCx = patch.u + patch.w * 0.5F;
            float patchCy = patch.v + patch.h * 0.5F;
            int splitRow = MathHelper.clamp((int) patchCy, 0, 8);
            boolean leftHalf = patchCx < SPLIT_X[splitRow];
            float sepShift = (leftHalf ? -finalSep : finalSep) * baseScale;

            float ox = (patchCx - 4.5F) * baseScale + sepShift;
            float oy = (patchCy - 4.5F) * baseScale;

            float dirX = (patchCx - 4.5F) + (leftHalf ? -0.9F : 0.9F);
            float dirY = (patchCy - 4.5F) - 0.6F;
            float len = Math.max(0.5F, MathHelper.sqrt(dirX * dirX + dirY * dirY));
            float baseSpeed = (isFinalPermanent ? 175.0F : 145.0F) + random.nextFloat() * 190.0F;
            float vx = (dirX / len) * baseSpeed + (random.nextFloat() - 0.5F) * 110.0F;
            float vy = (dirY / len) * baseSpeed - (75.0F + random.nextFloat() * 110.0F);

            float scale = patch.w == 2
                    ? (4.2F + random.nextFloat() * 2.2F)
                    : (3.6F + random.nextFloat() * 1.8F);
            if (isFinalPermanent) {
                scale *= 1.12F;
            }
            float drag = 1.9F + random.nextFloat() * 0.9F;
            float gravity = 500.0F + random.nextFloat() * 210.0F;
            float life = 0.42F + random.nextFloat() * 0.27F;
            float shade = 0.84F + random.nextFloat() * 0.16F;

            chunks[i] = new ParticleChunk(patch.u, patch.v, patch.w, patch.h,
                    ox, oy, vx, vy, scale, drag, gravity, life, shade);
        }

        this.crumbs = new ParticleChunk[crumbCount];
        for (int i = 0; i < crumbCount; i++) {
            Patch px = pixelPool.get(random.nextInt(pixelPool.size()));
            float patchCx = px.u + 0.5F;
            float patchCy = px.v + 0.5F;
            int splitRow = MathHelper.clamp(px.v, 0, 8);
            boolean leftHalf = patchCx < SPLIT_X[splitRow];
            float sepShift = (leftHalf ? -finalSep : finalSep) * baseScale;

            float ox = (patchCx - 4.5F) * baseScale + sepShift;
            float oy = (patchCy - 4.5F) * baseScale;

            double angle = random.nextDouble() * Math.PI * 2.0;
            float speed = (isFinalPermanent ? 210.0F : 175.0F) + random.nextFloat() * 240.0F;
            float vx = (float) Math.cos(angle) * speed + (leftHalf ? -45.0F : 45.0F);
            float vy = (float) Math.sin(angle) * speed - (65.0F + random.nextFloat() * 95.0F);

            float scale = (3.4F + random.nextFloat() * 2.6F) * (isFinalPermanent ? 1.10F : 1.0F);
            float drag = 2.2F + random.nextFloat() * 1.1F;
            float gravity = 380.0F + random.nextFloat() * 220.0F;
            float life = 0.28F + random.nextFloat() * 0.28F;
            float shade = 0.86F + random.nextFloat() * 0.14F;

            crumbs[i] = new ParticleChunk(px.u, px.v, 1, 1,
                    ox, oy, vx, vy, scale, drag, gravity, life, shade);
        }
    }

    public boolean isFinished() {
        return finished;
    }

    @Override
    protected void init() {
        if (startNanos == 0L) {
            startNanos = System.nanoTime();
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void renderBackground(DrawContext context) {
        // Rendered inside render() with animated dark crimson-black backdrop.
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (finished) return;
        if (startNanos == 0L) {
            startNanos = System.nanoTime();
        }
        float elapsed = (System.nanoTime() - startNanos) / 1_000_000_000.0F;

        if (!crackSoundPlayed && elapsed >= CRACK_TIME) {
            crackSoundPlayed = true;
            if (this.client != null) {
                float pitch = isFinalPermanent ? 0.78F : 1.0F;
                float vol = isFinalPermanent ? 1.0F : 0.95F;
                this.client.getSoundManager().play(
                        PositionedSoundInstance.master(HeartsOfCinder.HEART_CRACK_SOUND, pitch, vol));
            }
        }
        if (!shatterSoundPlayed && elapsed >= SHATTER_TIME) {
            shatterSoundPlayed = true;
            if (this.client != null) {
                float pitch = isFinalPermanent ? 0.72F : 1.0F;
                float vol = isFinalPermanent ? 1.0F : 0.95F;
                this.client.getSoundManager().play(
                        PositionedSoundInstance.master(HeartsOfCinder.HEART_SHATTER_SOUND, pitch, vol));
            }
        }
        if (isFinalPermanent) {
            if (!respawnRequested && elapsed >= FINAL_RESPAWN_REQUEST_TIME) {
                respawnRequested = true;
                HeartHudState.update(0, 0, 0, HeartHudState.getLastSleepStatus());
                if (this.deadPlayer != null) {
                    this.deadPlayer.requestRespawn();
                }
            }
            if (elapsed >= FINAL_MIN_BLACK_HOLD) {
                boolean respawned = this.client != null
                        && this.client.player != null
                        && this.client.player != this.deadPlayer
                        && this.client.player.isAlive();
                if (respawned || elapsed >= FINAL_RESPAWN_TIMEOUT) {
                    finished = true;
                    HeartsOfCinderClient.startRespawnFadeFromBlack();
                    if (this.client != null) {
                        this.client.setScreen(null);
                    }
                    // Keep this frame completely black so the handoff to the HUD fade overlay never flashes.
                    context.fill(0, 0, this.width, this.height, 0xFF000000);
                    return;
                }
            }
            if (elapsed >= FINAL_FADE_BLACK_END) {
                context.fill(0, 0, this.width, this.height, 0xFF000000);
                return;
            }
        } else if (elapsed >= END_TIME) {
            finished = true;
            HeartsOfCinderClient.applyDeathHeartRemoval(this.deadPlayer);
            if (this.client != null) {
                this.client.setScreen(this.nextScreen);
            }
            return;
        }

        float bgIn = MathHelper.clamp(elapsed / 0.14F, 0.0F, 1.0F);
        float maxBgAlpha = isFinalPermanent ? 0.90F : 0.84F;
        int bgAlpha = (int) (bgIn * maxBgAlpha * 255.0F);
        int bgRgb = isFinalPermanent ? 0x0B0204 : 0x0E0507;
        context.fill(0, 0, this.width, this.height, (bgAlpha << 24) | bgRgb);

        float centerX = this.width * 0.5F;
        float centerY = this.height * 0.5F;
        float baseScale = isFinalPermanent ? 9.0F : 8.0F;

        float shakeX = 0.0F;
        float shakeY = 0.0F;
        if (elapsed >= CRACK_TIME && elapsed < SHATTER_TIME) {
            float crackU = (elapsed - CRACK_TIME) / (SHATTER_TIME - CRACK_TIME);
            float amp = (isFinalPermanent ? 3.2F : 2.3F) * (0.55F + 0.45F * crackU);
            shakeX = MathHelper.sin(elapsed * 95.0F) * amp;
            shakeY = MathHelper.cos(elapsed * 112.0F) * amp * 0.65F;
        } else if (elapsed >= SHATTER_TIME && elapsed < SHATTER_TIME + 0.24F) {
            float u = (elapsed - SHATTER_TIME) / 0.24F;
            float decay = (1.0F - u) * (1.0F - u);
            float amp = (isFinalPermanent ? 8.5F : 5.5F) * decay;
            shakeX = MathHelper.sin(elapsed * 108.0F) * amp;
            shakeY = MathHelper.cos(elapsed * 94.0F) * amp * 0.8F;
        }

        Identifier texture = isTemporary ? CINDER_HEARTS : VANILLA_ICONS;
        int baseU = isTemporary ? 18 : 52;
        int baseV = isTemporary ? 0 : (isHardcore ? 45 : 0);
        int texW = isTemporary ? 27 : 256;
        int texH = isTemporary ? 36 : 256;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        if (elapsed < SHATTER_TIME) {
            renderIntactOrCrackedHeart(context, texture, baseU, baseV, texW, texH,
                    centerX + shakeX, centerY + shakeY, baseScale, elapsed);
        } else {
            renderExplosion(context, texture, baseU, baseV, texW, texH,
                    centerX + shakeX, centerY + shakeY, elapsed - SHATTER_TIME);
        }

        if (elapsed >= SHATTER_TIME && elapsed < SHATTER_TIME + 0.16F) {
            float u = (elapsed - SHATTER_TIME) / 0.16F;
            float flash = (1.0F - u) * (1.0F - u);
            int flashAlpha = (int) (flash * (isFinalPermanent ? 0.55F : 0.40F) * 255.0F);
            if (flashAlpha > 0) {
                int flashRgb = isTemporary ? 0xFFE5B3 : (isFinalPermanent ? 0xFF4A4A : 0xFFE0DC);
                context.fill(0, 0, this.width, this.height, (flashAlpha << 24) | flashRgb);
            }
        }

        if (isFinalPermanent && elapsed >= FINAL_FADE_BLACK_START) {
            float fadeU = MathHelper.clamp(
                    (elapsed - FINAL_FADE_BLACK_START) / (FINAL_FADE_BLACK_END - FINAL_FADE_BLACK_START),
                    0.0F, 1.0F);
            float smooth = fadeU * fadeU * (3.0F - 2.0F * fadeU);
            int blackAlpha = MathHelper.clamp(Math.round(smooth * 255.0F), 0, 255);
            if (blackAlpha > 0) {
                context.getMatrices().push();
                context.getMatrices().translate(0.0F, 0.0F, 400.0F);
                context.fill(0, 0, this.width, this.height, blackAlpha << 24);
                context.getMatrices().pop();
            }
        }

        context.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private void renderIntactOrCrackedHeart(DrawContext context, Identifier texture, int baseU, int baseV,
                                            int texW, int texH, float cx, float cy, float baseScale, float elapsed) {
        float popT = MathHelper.clamp(elapsed / 0.16F, 0.0F, 1.0F);
        float scale = baseScale * easeOutBack(popT);
        MatrixStack matrices = context.getMatrices();

        float glowAlpha = (isFinalPermanent ? 0.34F : 0.24F) * MathHelper.clamp(elapsed / 0.12F, 0.0F, 1.0F);
        if (glowAlpha > 0.01F) {
            RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE);
            matrices.push();
            matrices.translate(cx, cy, 199.0F);
            float gScale = scale * (1.22F + 0.06F * MathHelper.sin(elapsed * 22.0F));
            matrices.scale(gScale, gScale, 1.0F);
            matrices.translate(-4.5F, -4.5F, 0.0F);
            if (isTemporary) {
                context.setShaderColor(1.0F, 0.58F, 0.24F, glowAlpha);
            } else {
                context.setShaderColor(1.0F, 0.18F, 0.18F, glowAlpha);
            }
            context.drawTexture(texture, 0, 0, baseU, baseV, 9, 9, texW, texH);
            matrices.pop();
            RenderSystem.defaultBlendFunc();
        }

        context.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        if (elapsed < CRACK_TIME) {
            matrices.push();
            matrices.translate(cx, cy, 200.0F);
            matrices.scale(scale, scale, 1.0F);
            matrices.translate(-4.5F, -4.5F, 0.0F);
            context.drawTexture(texture, 0, 0, baseU, baseV, 9, 9, texW, texH);
            matrices.pop();
            return;
        }

        float crackU = MathHelper.clamp((elapsed - CRACK_TIME) / (SHATTER_TIME - CRACK_TIME), 0.0F, 1.0F);
        float eased = crackU * crackU;
        float sep = (isFinalPermanent ? 0.55F : 0.42F) * (0.35F + 0.65F * eased);
        float tiltDeg = (isFinalPermanent ? 8.5F : 6.0F) * crackU;

        drawHeartHalf(context, texture, baseU, baseV, texW, texH, cx, cy, scale, -sep, -tiltDeg, true);
        drawHeartHalf(context, texture, baseU, baseV, texW, texH, cx, cy, scale, sep, tiltDeg, false);

        float crackFlash = MathHelper.clamp(1.0F - crackU * 1.4F, 0.0F, 1.0F);
        int seamAlpha = (int) ((0.45F + 0.55F * crackFlash) * 255.0F);
        int seamRgb = isTemporary ? 0xFFE5B3 : 0xFFFFFF;
        int seamColor = (seamAlpha << 24) | seamRgb;
        matrices.push();
        matrices.translate(cx, cy, 202.0F);
        matrices.scale(scale, scale, 1.0F);
        matrices.translate(-4.5F, -4.5F, 0.0F);
        for (int y = 0; y < 9; y++) {
            float x = SPLIT_X[y] - 0.18F;
            context.fill(Math.round(x), y, Math.round(x) + 1, y + 1, seamColor);
        }
        matrices.pop();
    }

    private void drawHeartHalf(DrawContext context, Identifier texture, int baseU, int baseV, int texW, int texH,
                               float cx, float cy, float scale, float offsetUnits, float tiltDeg, boolean left) {
        MatrixStack matrices = context.getMatrices();
        matrices.push();
        matrices.translate(cx + offsetUnits * scale, cy, 200.0F);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(tiltDeg));
        matrices.scale(scale, scale, 1.0F);
        matrices.translate(-4.5F, -4.5F, 0.0F);
        for (int y = 0; y < 9; y++) {
            int split = SPLIT_X[y];
            int uOff = left ? 0 : split;
            int w = left ? split : 9 - split;
            if (w > 0) {
                context.drawTexture(texture, uOff, y, baseU + uOff, baseV + y, w, 1, texW, texH);
            }
        }
        matrices.pop();
    }

    private void renderExplosion(DrawContext context, Identifier texture, int baseU, int baseV,
                                 int texW, int texH, float cx, float cy, float t) {
        drawParticleGroup(context, texture, baseU, baseV, texW, texH, cx, cy, t, chunks, 200.0F);
        drawParticleGroup(context, texture, baseU, baseV, texW, texH, cx, cy, t, crumbs, 201.0F);
    }

    private void drawParticleGroup(DrawContext context, Identifier texture, int baseU, int baseV,
                                   int texW, int texH, float cx, float cy, float t,
                                   ParticleChunk[] group, float z) {
        MatrixStack matrices = context.getMatrices();
        for (ParticleChunk p : group) {
            if (t >= p.life) continue;
            float age = t / p.life;

            // Analytic exponential drag + gravity matches Minecraft's CrackParticle arc cleanly at any FPS.
            float damp = (1.0F - (float) Math.exp(-p.drag * t)) / p.drag;
            float px = cx + p.ox + p.vx * damp;
            float py = cy + p.oy + p.vy * damp + 0.5F * p.gravity * t * t;

            // Stay crisp and solid like Minecraft break/eat particles, then shrink away near end of life.
            float scaleMult = age < 0.65F
                    ? 1.0F
                    : 1.0F - ((age - 0.65F) / 0.35F) * ((age - 0.65F) / 0.35F);
            float scale = p.scale * scaleMult;
            if (scale <= 0.15F) continue;

            matrices.push();
            matrices.translate(px, py, z);
            matrices.scale(scale, scale, 1.0F);
            matrices.translate(-p.w * 0.5F, -p.h * 0.5F, 0.0F);
            context.setShaderColor(p.shade, p.shade, p.shade, 1.0F);
            context.drawTexture(texture, 0, 0, baseU + p.u, baseV + p.v, p.w, p.h, texW, texH);
            matrices.pop();
        }
    }

    private static boolean[][] parseMask(String... rows) {
        boolean[][] mask = new boolean[9][9];
        for (int y = 0; y < 9; y++) {
            for (int x = 0; x < 9; x++) {
                mask[y][x] = rows[y].charAt(x) == '#';
            }
        }
        return mask;
    }

    private static List<Patch> collectPatches(boolean[][] mask) {
        List<Patch> patches = new ArrayList<>();
        for (int size = 2; size <= 3; size++) {
            int minOpaque = size == 2 ? 3 : 5;
            for (int y = 0; y <= 9 - size; y++) {
                for (int x = 0; x <= 9 - size; x++) {
                    int opaque = 0;
                    for (int dy = 0; dy < size; dy++) {
                        for (int dx = 0; dx < size; dx++) {
                            if (mask[y + dy][x + dx]) opaque++;
                        }
                    }
                    if (opaque >= minOpaque) {
                        patches.add(new Patch(x, y, size, size));
                        // Bias slightly toward chunky 2x2 eating-style fragments.
                        if (size == 2) {
                            patches.add(new Patch(x, y, size, size));
                        }
                    }
                }
            }
        }
        return patches;
    }

    private static List<Patch> collectSinglePixels(boolean[][] mask) {
        List<Patch> pixels = new ArrayList<>();
        for (int y = 0; y < 9; y++) {
            for (int x = 0; x < 9; x++) {
                if (mask[y][x]) {
                    pixels.add(new Patch(x, y, 1, 1));
                }
            }
        }
        return pixels;
    }

    private static float easeOutBack(float t) {
        float c1 = 1.70158F;
        float c3 = c1 + 1.0F;
        float x = MathHelper.clamp(t, 0.0F, 1.0F) - 1.0F;
        return 1.0F + c3 * x * x * x + c1 * x * x;
    }

    private record Patch(int u, int v, int w, int h) {}

    private record ParticleChunk(int u, int v, int w, int h, float ox, float oy,
                                 float vx, float vy, float scale, float drag,
                                 float gravity, float life, float shade) {}
}
