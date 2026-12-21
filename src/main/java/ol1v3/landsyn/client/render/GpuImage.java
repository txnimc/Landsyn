package ol1v3.landsyn.client.render;

//? if >=1.21.6 {
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;

// A texture the map owns, filled from ARGB pixels, with box-filtered mip levels. Render thread only.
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

    // Uploads argb (size by size, row by row) and its mip levels.
    public void upload(int[] argb) {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        int[] level = argb;
        int s = size;
        for (int mip = 0; mip < texture.getMipLevels(); mip++) {
            try (NativeImage image = new NativeImage(s, s, false)) {
                for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) image.setPixel(x, y, level[x + y * s]);
                image.writeToGpuTexture(encoder, texture, mip, 0, 0, 0);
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
//?} else {
/*import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import ol1v3.landsyn.client.legacy.GpuTextureView;

// A texture the map owns, filled from ARGB pixels, with box-filtered mip levels. Render thread only.
public final class GpuImage implements AutoCloseable {
    public final GpuTextureView view;
    public final int size;
    private final int mipLevels;

    public GpuImage(String label, int size, int mipLevels) {
        this.size = size;
        this.mipLevels = mipLevels;
        this.view = new GpuTextureView(TextureUtil.generateTextureId());
        TextureUtil.prepareImage(view.id, mipLevels - 1, size, size);
    }

    // Uploads argb (size by size, row by row) and its mip levels.
    public void upload(int[] argb) {
        int[] level = argb;
        int s = size;
        for (int mip = 0; mip < mipLevels; mip++) {
            try (NativeImage image = new NativeImage(s, s, false)) {
                for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
                    int c = level[x + y * s];
                    // ARGB to the ABGR NativeImage keeps
                    image.setPixelRGBA(x, y, c & 0xFF00FF00 | (c >> 16) & 0xFF | (c & 0xFF) << 16);
                }
                com.mojang.blaze3d.platform.GlStateManager._bindTexture(view.id);
                image.upload(mip, 0, 0, 0, 0, s, s, false, false, false, false);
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
    }
}
*///?}
