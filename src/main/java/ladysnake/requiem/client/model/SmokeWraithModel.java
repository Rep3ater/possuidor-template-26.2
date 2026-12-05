package ladysnake.requiem.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import ladysnake.requiem.Requiem;
import net.minecraft.client.model.VexModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;

/** The vanilla Vex model with a leaf crest attached to its animated head. */
public final class SmokeWraithModel extends VexModel {
    public static final ModelLayerLocation CREST_LAYER = new ModelLayerLocation(Requiem.id("smoke_wraith"), "crest");
    private final ModelPart head;
    private final ModelPart crest;
    private int tint = -1;

    public SmokeWraithModel(ModelPart vex, ModelPart crest) {
        super(vex);
        head = root().getChild("head");
        this.crest = crest;
    }

    public static LayerDefinition createCrestLayer() {
        var mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("leaf", CubeListBuilder.create()
            .texOffs(0, 0).addBox(-4, -12, -1.5F, 8, 9, 0), PartPose.ZERO);
        return LayerDefinition.create(mesh, 16, 9);
    }

    public void setTint(int tint) {
        this.tint = tint;
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer vertices, int light, int overlay, int color) {
        super.renderToBuffer(pose, vertices, light, overlay, tint);
    }

    public void renderCrest(PoseStack pose, VertexConsumer vertices, int light, int overlay) {
        pose.pushPose();
        try {
            root().translateAndRotate(pose);
            head.translateAndRotate(pose);
            crest.render(pose, vertices, light, overlay, tint | 0x00FFFFFF);
        } finally {
            pose.popPose();
        }
    }
}
