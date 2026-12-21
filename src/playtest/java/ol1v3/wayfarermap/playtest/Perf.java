package ol1v3.wayfarermap.playtest;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import jdk.jfr.Configuration;
import jdk.jfr.Recording;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import ol1v3.comparator.api.Checks;
import ol1v3.wayfarermap.client.ClientMap;
import ol1v3.wayfarermap.server.PlayerMap;
import ol1v3.wayfarermap.server.ServerMaps;

/**
 * Performance windows for {@code dev/playtest/client/perf.txt}: each one a JFR recording (method samples and allocations)
 * with frame rate, server tick time, heap and garbage collection, written to {@code <out>/perf/}.
 */
final class Perf {
    private static Recording recording;
    private static String name;
    private static Thread sampler;
    private static final List<int[]> FPS = new ArrayList<>();
    private static final List<Double> MSPT = new ArrayList<>();
    private static long gcCount, gcTime, started;

    private Perf() {
    }

    static Path out() {
        return Path.of(System.getProperty("comparator.playtest", ".")).resolve("perf");
    }

    static void register() {
        Checks.registerWithArgument("perf_start", arg -> {
            try {
                Minecraft mc = Minecraft.getInstance();
                mc.options.framerateLimit().set(260);
                mc.options.enableVsync().set(false);
                mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
                name = arg.trim();
                Files.createDirectories(out());
                recording = new Recording(Configuration.getConfiguration("profile"));
                recording.setName(name);
                recording.start();
                FPS.clear();
                MSPT.clear();
                gcCount = gcTime = 0;
                for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
                    gcCount -= gc.getCollectionCount();
                    gcTime -= gc.getCollectionTime();
                }
                started = System.nanoTime();
                sampler = new Thread(() -> {
                    try {
                        while (!Thread.currentThread().isInterrupted()) {
                            Thread.sleep(500);
                            synchronized (FPS) {
                                FPS.add(new int[] {mc.getFps()});
                                var server = mc.getSingleplayerServer();
                                if (server != null) MSPT.add(server.getAverageTickTimeNanos() / 1e6);
                            }
                        }
                    } catch (InterruptedException ignored) {
                    }
                }, "perf sampler");
                sampler.setDaemon(true);
                sampler.start();
                return Checks.result(true, "recording " + name);
            } catch (Exception e) {
                return Checks.result(false, e.toString());
            }
        });
        Checks.register("perf_stop", () -> {
            try {
                sampler.interrupt();
                recording.stop();
                Path file = out().resolve(name + ".jfr");
                recording.dump(file);
                recording.close();
                for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
                    gcCount += gc.getCollectionCount();
                    gcTime += gc.getCollectionTime();
                }
                String line;
                synchronized (FPS) {
                    // the first second counts frames from before the window
                    List<int[]> fps = FPS.size() > 2 ? FPS.subList(2, FPS.size()) : FPS;
                    double avg = fps.stream().mapToInt(f -> f[0]).average().orElse(0);
                    int min = fps.stream().mapToInt(f -> f[0]).min().orElse(0);
                    double mspt = MSPT.stream().mapToDouble(d -> d).average().orElse(0), worst = MSPT.stream().mapToDouble(d -> d).max().orElse(0);
                    Runtime rt = Runtime.getRuntime();
                    line = String.format("%s: %.0f s, fps avg %.0f min %d, server tick avg %.2f ms (worst 10 s average %.2f), gc %d runs %d ms, heap %d MB of %d",
                        name, (System.nanoTime() - started) / 1e9, avg, min, mspt, worst, gcCount, gcTime, (rt.totalMemory() - rt.freeMemory()) >> 20, rt.maxMemory() >> 20);
                }
                Files.writeString(out().resolve("summary.txt"), line + "\n", java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
                return Checks.result(true, line);
            } catch (Exception e) {
                return Checks.result(false, e.toString());
            }
        });
        // java perf_file: how long the player's map takes to save and to load, and how big it is
        Checks.register("perf_file", () -> {
            try {
                var server = Minecraft.getInstance().getSingleplayerServer();
                var player = server.getPlayerList().getPlayers().getFirst();
                PlayerMap map = ServerMaps.map(player);
                Path file = out().resolve("map_copy.dat");
                long a = System.nanoTime();
                map.save(file, false);
                long b = System.nanoTime();
                PlayerMap read = PlayerMap.load(file);
                long c = System.nanoTime();
                int chunks = map.areas.values().stream().mapToInt(area -> area.chunks.size()).sum();
                String line = String.format("map file: %d chunks in %d areas, %d KB, saved in %.0f ms, loaded in %.0f ms; client holds %d chunks, %d glimpses",
                    chunks, map.areas.size(), Files.size(file) >> 10, (b - a) / 1e6, (c - b) / 1e6, ClientMap.chunks().size(), ClientMap.GLIMPSES.size());
                Files.writeString(out().resolve("summary.txt"), line + "\n", java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
                Files.delete(file);
                return Checks.result(read.areas.size() == map.areas.size(), line);
            } catch (Exception e) {
                return Checks.result(false, e.toString());
            }
        });
    }
}
