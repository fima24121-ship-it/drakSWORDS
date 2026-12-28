package dev.darkkatana;

import net.minecraft.client.render.VertexConsumer;

/** Draws everything as a black silhouette. */
final class TintConsumer implements VertexConsumer {
    private final VertexConsumer d;

    TintConsumer(VertexConsumer d) { this.d = d; }

    public VertexConsumer vertex(double x, double y, double z) { d.vertex(x, y, z); return this; }
    public VertexConsumer color(int r, int g, int b, int a) { d.color(7, 7, 12, 255); return this; }
    public VertexConsumer texture(float u, float v) { d.texture(u, v); return this; }
    public VertexConsumer overlay(int u, int v) { d.overlay(u, v); return this; }
    public VertexConsumer light(int u, int v) { d.light(u, v); return this; }
    public VertexConsumer normal(float x, float y, float z) { d.normal(x, y, z); return this; }
    public void next() { d.next(); }
    public void fixedColor(int r, int g, int b, int a) { }
    public void unfixColor() { }
}
