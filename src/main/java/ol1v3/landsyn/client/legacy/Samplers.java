package ol1v3.landsyn.client.legacy;

//? if <1.21.6 {
/*/// The newer game's sampler cache, as far as the map uses it.
public final class Samplers {
    private Samplers() {
    }

    public static GpuSampler getRepeat(FilterMode filter, boolean mipmaps) {
        return new GpuSampler(true, filter == FilterMode.LINEAR, mipmaps);
    }

    public static GpuSampler getRepeat(FilterMode filter) {
        return getRepeat(filter, false);
    }

    public static GpuSampler getClampToEdge(FilterMode filter, boolean mipmaps) {
        return new GpuSampler(false, filter == FilterMode.LINEAR, mipmaps);
    }

    public static GpuSampler getClampToEdge(FilterMode filter) {
        return getClampToEdge(filter, false);
    }
}
*///?}
