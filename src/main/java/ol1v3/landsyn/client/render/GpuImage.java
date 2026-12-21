package ol1v3.landsyn.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;

/** A texture the map owns, filled from ARGB pixels, with box-filtered mip levels. Render thread only. */
public final class GpuImage implements AutoCloseable {
    public final GpuTexture texture;
    public final GpuTextureView view;
    public final int size;

    public GpuImage(String label, int size, int mipLevels) {
        GpuDevice device = RenderSystem.getDevice();
        this.size = size;
        this.texture = device.createTexture(label, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, size, size, 1, mipLevels);
        this.view = device.createTextureView(texture);
    }

    /** Uploads {@code argb} (size by size, row by row) and its mip levels. */
    public void upload(int[] argb) {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        int[] level = argb;
        int s = size;
        for (int mip = 0; mip < texture.getMipLevels(); mip++) {
            try (NativeImage image = new NativeImage(s, s, false)) {
                for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) image.setPixel(x, y, level[x + y * s]);
                //? if >=26.4 {
                image.writeToGpuTexture(encoder, texture, mip, 0, 0, 0);
                //?} else
                /*encoder.writeToTexture(texture, image, mip, 0, 0, 0, s, s, 0, 0);*/
            }
            if (s == 1) break;
            level = halve(level, s);
            s >>= 1;
        }
    }

    private static int[] halve(int[] src, int s) {
        int h = s >> 1;
        int[] out = new int[h * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < h; x++) {
                int a = src[2 * x + 2 * y * s], b = src[2 * x + 1 + 2 * y * s], c = src[2 * x + (2 * y + 1) * s], d = src[2 * x + 1 + (2 * y + 1) * s];
                int r = 0;
                for (int shift = 0; shift < 32; shift += 8) {
                    int v = ((a >>> shift) & 255) + ((b >>> shift) & 255) + ((c >>> shift) & 255) + ((d >>> shift) & 255);
                    r |= ((v + 2) >> 2) << shift;
                }
                out[x + y * h] = r;
            }
        }
        return out;
    }

    @Override
    public void close() {
        view.close();
        texture.close();
    }
}
