package net.p3pp3rf1y.sophisticatedstorage.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Matrix4f;
import com.mojang.math.Vector4f;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Pre-baked glyph vertex cache for barrel count labels; falls back on nonstandard font output. */
final class CountGlyphMesh implements MultiBufferSource {
	private static final int MAX_VERTICES = 128;
	private static final ThreadLocal<Vector4f> SCRATCH_POSITION = ThreadLocal.withInitial(Vector4f::new);
	private final List<Run> runs = new ArrayList<>();
	private int vertices;
	private boolean frozen;

	@Override
	public VertexConsumer getBuffer(RenderType type) {
		if (frozen) {
			throw new IllegalStateException("Count glyph mesh already frozen");
		}
		if (runs.isEmpty() || runs.get(runs.size() - 1).type != type) {
			runs.add(new Run(type));
		}
		return runs.get(runs.size() - 1);
	}

	void freeze() {
		for (Run run : runs) {
			run.data = Arrays.copyOf(run.data, run.size);
		}
		frozen = true;
	}

	boolean isEmpty() {
		return vertices == 0;
	}

	void render(Matrix4f pose, MultiBufferSource buffers, int color, int light) {
		if (!frozen) {
			throw new IllegalStateException("Count glyph mesh not frozen");
		}
		if ((color & 0xFC000000) == 0) {
			color |= 0xFF000000;
		}
		int r = (color >>> 16) & 0xFF;
		int g = (color >>> 8) & 0xFF;
		int b = color & 0xFF;
		int a = color >>> 24;

		Vector4f position = SCRATCH_POSITION.get();
		for (Run run : runs) {
			VertexConsumer output = buffers.getBuffer(run.type);
			for (int i = 0; i < run.size; i += 5) {
				position.set(run.data[i], run.data[i + 1], run.data[i + 2], 1.0F);
				position.transform(pose);
				output.vertex(position.x(), position.y(), position.z());
				output.color(r, g, b, a);
				output.uv(run.data[i + 3], run.data[i + 4]);
				output.uv2(light);
				output.endVertex();
			}
		}
	}

	private static UnsupportedOperationException unsupported() {
		return new UnsupportedOperationException("Nonstandard count glyph output; use original font renderer");
	}

	private final class Run implements VertexConsumer {
		private final RenderType type;
		private float[] data = new float[40];
		private int size;
		private float x;
		private float y;
		private float z;
		private float u;
		private float v;

		Run(RenderType type) {
			this.type = type;
		}

		@Override
		public VertexConsumer vertex(double x, double y, double z) {
			this.x = (float) x;
			this.y = (float) y;
			this.z = (float) z;
			return this;
		}

		@Override
		public VertexConsumer color(int r, int g, int b, int a) {
			if (r == 255 && g == 255 && b == 255 && a == 255) {
				return this;
			}
			throw unsupported();
		}

		@Override
		public VertexConsumer uv(float u, float v) {
			this.u = u;
			this.v = v;
			return this;
		}

		@Override
		public VertexConsumer overlayCoords(int u, int v) {
			throw unsupported();
		}

		@Override
		public VertexConsumer uv2(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer normal(float x, float y, float z) {
			throw unsupported();
		}

		@Override
		public void defaultColor(int r, int g, int b, int a) {
			throw unsupported();
		}

		@Override
		public void unsetDefaultColor() {
			throw unsupported();
		}

		@Override
		public void endVertex() {
			if (++vertices > MAX_VERTICES) {
				throw unsupported();
			}
			if (size + 5 > data.length) {
				data = Arrays.copyOf(data, data.length * 2);
			}
			data[size++] = x;
			data[size++] = y;
			data[size++] = z;
			data[size++] = u;
			data[size++] = v;
		}
	}
}
