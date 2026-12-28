package dev.darkkatana;

import net.minecraft.client.model.*;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformation;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;

/** One weapon: a long curved katana with a toothed housing on the spine; in gun mode a barrel unfolds from it. */
public final class KatanaRenderer {
    private static final Identifier TEXTURE = new Identifier("darkkatana", "textures/entity/katana.png");
    private static ModelPart root;
    private static final ModelPart[] links = new ModelPart[5];

    private static void build() {
        ModelData data = new ModelData();
        ModelPartData r = data.getRoot();
        // Reference-inspired sword-gun silhouette: a very broad, flat, angular blade
        // extends down from the weapon, while the chunky gun housing sits behind its spine.
        ModelPartBuilder weapon = ModelPartBuilder.create()
            // compact grip / pommel
            .uv(32, 0).cuboid(-0.65f, -5.8f, -0.65f, 1.3f, 5.8f, 1.3f)
            .uv(32, 0).cuboid(-0.85f, -4.8f, -0.85f, 1.7f, 0.45f, 1.7f)
            .uv(32, 0).cuboid(-0.85f, -3.4f, -0.85f, 1.7f, 0.45f, 1.7f)
            // broad planar blade, stepped into a long asymmetric wedge
            .uv(0, 0).cuboid(-0.45f, -9.0f, -0.15f, 0.9f, 2.0f, 4.4f)
            .uv(0, 0).cuboid(-0.45f, -11.0f, -0.10f, 0.9f, 2.0f, 5.3f)
            .uv(0, 0).cuboid(-0.45f, -14.0f, 0.00f, 0.9f, 3.0f, 6.2f)
            .uv(0, 0).cuboid(-0.42f, -18.0f, 0.10f, 0.84f, 4.0f, 6.0f)
            .uv(0, 0).cuboid(-0.38f, -22.0f, 0.20f, 0.76f, 4.0f, 5.0f)
            .uv(0, 0).cuboid(-0.32f, -26.0f, 0.30f, 0.64f, 4.0f, 3.8f)
            .uv(0, 0).cuboid(-0.24f, -30.0f, 0.40f, 0.48f, 4.0f, 2.5f)
            .uv(16, 0).cuboid(-0.16f, -34.0f, 0.50f, 0.32f, 4.0f, 1.2f)
            .uv(16, 0).cuboid(-0.08f, -37.2f, 0.56f, 0.16f, 3.2f, 0.45f)
            // edge bevel / raised spine details
            .uv(16, 0).cuboid(-0.18f, -33.8f, 0.88f, 0.36f, 25.0f, 0.28f)
            .uv(32, 16).cuboid(-0.9f, -8.0f, -0.8f, 1.8f, 1.0f, 1.8f); // guard
        r.addChild("katana", weapon, ModelTransform.NONE);

        // Large angular gun body is mounted behind the blade, at the upper spine.
        ModelPartBuilder jaw = ModelPartBuilder.create()
            .uv(32, 16).cuboid(-1.6f, -18.8f, -4.8f, 3.2f, 9.0f, 3.4f)
            .uv(32, 16).cuboid(-2.2f, -17.8f, -4.2f, 4.4f, 2.6f, 2.8f)
            .uv(32, 16).cuboid(-1.8f, -12.8f, -4.5f, 3.6f, 2.0f, 3.0f)
            .uv(16, 0).cuboid(-1.3f, -10.6f, -4.0f, 2.6f, 1.3f, 2.2f)
            // angular upper receiver / sight block
            .uv(32, 0).cuboid(-1.2f, -20.0f, -5.3f, 2.4f, 1.8f, 1.6f)
            .uv(16, 0).cuboid(-0.7f, -21.0f, -5.0f, 1.4f, 1.0f, 1.4f);
        for (int k = 0; k < 4; k++) {
            jaw.uv(0, 0).cuboid(-0.55f, -10.0f - k * 1.9f, -2.0f, 1.1f, 1.1f, 1.2f);
        }
        r.addChild("jaw", jaw, ModelTransform.NONE);

        // Fold-out barrel remains tucked behind the blade and appears in gun mode.
        ModelPartBuilder barrel = ModelPartBuilder.create()
            .uv(32, 16).cuboid(-0.85f, -31.0f, -5.8f, 1.7f, 12.5f, 1.7f)
            .uv(0, 0).cuboid(-1.25f, -32.8f, -6.2f, 2.5f, 1.8f, 2.5f)
            .uv(32, 0).cuboid(-0.3f, -28.0f, -6.7f, 0.6f, 1.4f, 0.6f)
            .uv(32, 16).cuboid(-1.1f, -24.0f, -6.0f, 2.2f, 1.0f, 2.2f);
        r.addChild("barrel", barrel, ModelTransform.NONE);
        ModelPartData prev = r.addChild("chain", ModelPartBuilder.create(), ModelTransform.pivot(0, 0.9f, 0));
        for (int i = 0; i < 5; i++) {
            prev = prev.addChild("l" + i, ModelPartBuilder.create().uv(0, 16).cuboid(-0.45f, 0, -0.45f, 0.9f, 1.4f, 0.9f),
                ModelTransform.pivot(0, i == 0 ? 0 : 1.2f, 0));
        }
        // a dark steel diamond at the end of the chain
        prev.addChild("diamond", ModelPartBuilder.create().uv(16, 16).cuboid(-1, -1, -1, 2, 2, 2),
            ModelTransform.of(0, 3.2f, 0, 0.785f, 0, 0.785f));
        prev.addChild("diamond2", ModelPartBuilder.create().uv(0, 16).cuboid(-0.7f, -0.7f, -0.7f, 1.4f, 1.4f, 1.4f),
            ModelTransform.of(0, 3.2f, 0, 0, 0.785f, 0.785f));
        root = TexturedModelData.of(data, 64, 64).createModel();
        ModelPart part = root.getChild("chain");
        for (int i = 0; i < 5; i++) { part = part.getChild("l" + i); links[i] = part; }
    }

    public static void render(ItemStack stack, ModelTransformation.Mode mode, MatrixStack matrices,
                              VertexConsumerProvider consumers, int light, int overlay) {
        if (root == null) build();
        boolean katana = DarkKatana.katanaMode(stack);
        root.getChild("barrel").visible = !katana;
        float t = (System.currentTimeMillis() % 100000) / 1000f;
        for (int i = 0; i < 5; i++) { // each link follows the one above it
            links[i].roll = Fx.chain * 0.55f + (float) Math.sin(t * 2.2 + i) * 0.05f;
            links[i].pitch = Fx.chain * 0.3f + (float) Math.cos(t * 1.7 + i) * 0.04f;
        }
        matrices.push();
        matrices.translate(0.5, 0.5 - 3 / 16.0, 0.5);
        matrices.scale(1, -1, -1);
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutout(TEXTURE));
        root.render(matrices, vc, light, OverlayTexture.DEFAULT_UV);
        matrices.pop();
    }
}
