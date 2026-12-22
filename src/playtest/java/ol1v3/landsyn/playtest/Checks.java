package ol1v3.landsyn.playtest;

import net.minecraft.resources.Identifier;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import ol1v3.comparator.api.CheckSet;
import ol1v3.landsyn.api.LandsynApi;
import ol1v3.landsyn.client.ClientMap;
import ol1v3.landsyn.client.Dive;
import ol1v3.landsyn.client.MapExport;
import ol1v3.landsyn.client.MapScreen;
import ol1v3.landsyn.client.render.RegionCache;
import ol1v3.landsyn.data.PinType;
import ol1v3.landsyn.net.Msg;
import ol1v3.landsyn.platform.Platform;
import ol1v3.landsyn.server.Discoveries;

/**
 * This mod's playtest checks, run from a script with `java <name> [argument]` (dev/playtest/README.md). This source
 * set (src/playtest) is only part of dev runs: nothing here is in the release jar. It sees all of the mod's code.
 * Comparator calls {@link #register()} once the test world has loaded.
 */
public final class Checks implements CheckSet {
    @Override
    public void register() {
        Perf.register();
        MpChecks.register();
        // java migrated <least chunks>: every map in <world>/landsyn/players reads back, with at least that many places in all
        ol1v3.comparator.api.Checks.registerWithArgument("migrated", arg -> {
            var server = Minecraft.getInstance().getSingleplayerServer();
            java.nio.file.Path dir = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("landsyn/players");
            int files = 0, chunks = 0, pins = 0, ink = 0, landmarks = 0;
            boolean clean = true;
            try (var list = java.nio.file.Files.newDirectoryStream(dir, "*.dat")) {
                for (var f : list) {
                    var map = ol1v3.landsyn.server.PlayerMap.load(f);
                    files++;
                    clean &= map.setAside == null;
                    for (var a : map.areas.values()) chunks += a.chunks.size();
                    for (var l : map.pins.values()) pins += l.size();
                    for (var l : map.ink.values()) ink += l.size();
                    landmarks += map.landmarks.size();
                }
            } catch (Exception e) {
                return ol1v3.comparator.api.Checks.result(false, e.toString());
            }
            return ol1v3.comparator.api.Checks.result(clean && files > 0 && chunks >= Integer.parseInt(arg.trim()),
                files + " maps, " + chunks + " places, " + pins + " pins, " + ink + " ink lines, " + landmarks + " landmarks, all read: " + clean);
        });
        // java map_key_is <key>: the map key's binding, e.g. key.keyboard.n
        ol1v3.comparator.api.Checks.registerWithArgument("map_key_is", arg -> ol1v3.comparator.api.Checks.result(
            ol1v3.landsyn.client.MapKey.KEY.saveString().equals(arg.trim()), "bound to " + ol1v3.landsyn.client.MapKey.KEY.saveString()));
        ol1v3.comparator.api.Checks.registerWithArgument("reveal_radius", arg -> ol1v3.comparator.api.Checks.result(
            ol1v3.landsyn.MapConfig.revealRadius == Integer.parseInt(arg.trim()), "revealRadius " + ol1v3.landsyn.MapConfig.revealRadius));
        ol1v3.comparator.api.Checks.register("platform", () -> ol1v3.comparator.api.Checks.result(Platform.get() != null,
            "platform " + (Platform.get() == null ? "missing" : Platform.get().loader())));

        ol1v3.comparator.api.Checks.register("map_server_ready", () -> ol1v3.comparator.api.Checks.result(ClientMap.serverHasMod,
            "server answered the map hello: " + ClientMap.serverHasMod + ", dimension " + ClientMap.dimension));

        ol1v3.comparator.api.Checks.registerWithArgument("map_has_chunks", arg -> {
            int want = Integer.parseInt(arg.trim());
            return ol1v3.comparator.api.Checks.result(ClientMap.chunks().size() >= want,
                ClientMap.chunks().size() + " chunks explored in " + ClientMap.dimension + " (want " + want + ")");
        });

        // a pin of each kind near the explored area, and a revealed boss landmark through the API
        ol1v3.comparator.api.Checks.register("add_test_markers", () -> {
            String[] names = {"Camp", "Old Farm", "Home", "Cave", "", "Lookout"};
            int[][] spots = {{-120, 30}, {60, -110}, {-10, 10}, {200, -60}, {150, 140}, {-260, -120}};
            for (int i = 0; i < spots.length; i++) {
                int type = i;
                int[] s = spots[i];
                String label = names[i];
                ClientMap.send(Msg.build(Msg.C_ADD_PIN, out -> {
                    out.writeInt(s[0]);
                    out.writeInt(s[1]);
                    out.writeByte(type);
                    out.writeUTF(label);
                }));
            }
            var server = Minecraft.getInstance().getSingleplayerServer();
            server.execute(() -> {
                for (ServerPlayer player : server.getPlayerList().getPlayers())
                    LandsynApi.revealLandmark(player, "test:elder", player.level(), 90, 60, "landsyn:boss", "The Elder");
            });
            return ol1v3.comparator.api.Checks.result(true, "asked for 6 pins and a landmark");
        });

        // java open_map <x> <z> <blocks per gui pixel>
        ol1v3.comparator.api.Checks.registerWithArgument("open_map", arg -> {
            String[] p = arg.trim().split("\\s+");
            MapScreen screen = Minecraft.getInstance().gui.screen() instanceof MapScreen open ? open : new MapScreen();
            screen.lookAt(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Float.parseFloat(p[2]));
            if (Minecraft.getInstance().gui.screen() != screen) Minecraft.getInstance().gui.setScreen(screen);
            return ol1v3.comparator.api.Checks.result(true, "map open at " + arg.trim());
        });

        // java map_here <blocks per gui pixel>: the map centred on the player
        ol1v3.comparator.api.Checks.registerWithArgument("map_here", arg -> {
            MapScreen screen = Minecraft.getInstance().gui.screen() instanceof MapScreen open ? open : new MapScreen();
            var player = Minecraft.getInstance().player;
            screen.lookAt(player.getX(), player.getZ(), Float.parseFloat(arg.trim()));
            if (Minecraft.getInstance().gui.screen() != screen) Minecraft.getInstance().gui.setScreen(screen);
            return ol1v3.comparator.api.Checks.result(true, "map open at the player, " + arg.trim());
        });

        // java dive <0..1>: the way between the world and the map, frozen at one moment (world and map blend from 0.30 to 0.62)
        ol1v3.comparator.api.Checks.registerWithArgument("dive", arg -> {
            boolean possible = Dive.possible();
            if (!(Minecraft.getInstance().gui.screen() instanceof MapScreen)) Minecraft.getInstance().gui.setScreen(new MapScreen());
            Dive.hold(Float.parseFloat(arg.trim()));
            return ol1v3.comparator.api.Checks.result(possible, "dive held at " + arg.trim() + ", open sky: " + possible);
        });

        // java map_layer <0..2>: looks at a layer
        ol1v3.comparator.api.Checks.registerWithArgument("map_layer", arg -> {
            ClientMap.look(Integer.parseInt(arg.trim()));
            return ol1v3.comparator.api.Checks.result(ClientMap.layered(), "layer " + arg.trim() + ", the player's is " + ClientMap.ownLayer());
        });
        // java own_layer <0..2>: the player is in this one, and the map shows it
        ol1v3.comparator.api.Checks.registerWithArgument("own_layer", arg -> ol1v3.comparator.api.Checks.result(
            ClientMap.ownLayer() == Integer.parseInt(arg.trim()) && ClientMap.layer() == ClientMap.ownLayer(), "in layer " + ClientMap.ownLayer() + ", shown " + ClientMap.layer()));

        // java ink_draw: a few lines with the pen, slow, quick and in a round, and a drop
        ol1v3.comparator.api.Checks.register("ink_draw", () -> {
            if (!(Minecraft.getInstance().gui.screen() instanceof MapScreen map)) return ol1v3.comparator.api.Checks.result(false, "no map open");
            int w = map.width, h = map.height;
            double[] wave = new double[120], ring = new double[160], curl = new double[240];
            for (int i = 0; i < 60; i++) {
                wave[i * 2] = w * 0.12 + i * w * 0.006;
                wave[i * 2 + 1] = h * 0.3 + Math.sin(i * 0.21) * 26 + (i % 2) * 1.6;
            }
            for (int i = 0; i < 80; i++) {
                ring[i * 2] = w * 0.66 + Math.cos(i * 0.082 - 1) * (46 + i * 0.05);
                ring[i * 2 + 1] = h * 0.34 + Math.sin(i * 0.082 - 1) * (34 + i * 0.05);
            }
            for (int i = 0; i < 120; i++) {
                curl[i * 2] = w * 0.2 + i * w * 0.0042 + Math.cos(i * 0.26) * 17;
                curl[i * 2 + 1] = h * 0.72 + Math.sin(i * 0.26) * 17;
            }
            map.debugDraw(wave, 160);
            map.debugDraw(ring, 420);
            map.debugDraw(curl, 700);
            map.debugDraw(new double[] {w * 0.80, h * 0.80, w * 0.64, h * 0.52}, 500);
            map.debugDraw(new double[] {w * 0.655, h * 0.60, w * 0.64, h * 0.52, w * 0.68, h * 0.55}, 260);
            map.debugDraw(new double[] {w * 0.82, h * 0.84, w * 0.82, h * 0.84}, 100);
            return ol1v3.comparator.api.Checks.result(true, ClientMap.INK.size() + " lines");
        });
        // java ink <n>: so many lines on this map, all of them kept (they have their numbers)
        ol1v3.comparator.api.Checks.registerWithArgument("ink", arg -> ol1v3.comparator.api.Checks.result(
            ClientMap.INK.size() == Integer.parseInt(arg.trim()) && ClientMap.INK.stream().allMatch(l -> l.id() != 0), ClientMap.INK.size() + " lines"));
        // java ink_mouse: D, then a line with the mouse itself (it is done a moment later)
        ol1v3.comparator.api.Checks.register("ink_mouse", () -> {
            if (!(Minecraft.getInstance().gui.screen() instanceof MapScreen map)) return ol1v3.comparator.api.Checks.result(false, "no map open");
            map.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_D, 0, 0, false));
            var left = new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0);
            map.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(200, 200, left), false);
            map.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(330, 150, left), 130, -50);
            map.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(330, 150, left));
            return ol1v3.comparator.api.Checks.result(true, "drawn");
        });
        ol1v3.comparator.api.Checks.register("ink_undo", () -> {
            if (!(Minecraft.getInstance().gui.screen() instanceof MapScreen map)) return ol1v3.comparator.api.Checks.result(false, "no map open");
            map.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_Z, 0, com.mojang.blaze3d.platform.InputConstants.MOD_CONTROL, false));
            return ol1v3.comparator.api.Checks.result(true, ClientMap.INK.size() + " lines");
        });
        // java teleport_click: right-click the middle of the map, then the menu's row
        ol1v3.comparator.api.Checks.register("teleport_click", () -> {
            if (!(Minecraft.getInstance().gui.screen() instanceof MapScreen map)) return ol1v3.comparator.api.Checks.result(false, "no map open");
            double x = map.width / 2.0, y = map.height / 2.0;
            map.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT, 0)), false);
            map.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(x + 10, y + 8, new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
            return ol1v3.comparator.api.Checks.result(!(Minecraft.getInstance().gui.screen() instanceof MapScreen), "map closed");
        });
        // java standing_near <x> <z> [<lowest y> <highest y>]: the player is on the ground there
        ol1v3.comparator.api.Checks.registerWithArgument("standing_near", arg -> {
            String[] a = arg.trim().split("\\s+");
            var p = Minecraft.getInstance().player;
            double dx = p.getX() - Double.parseDouble(a[0]), dz = p.getZ() - Double.parseDouble(a[1]);
            boolean height = a.length < 4 || p.getY() >= Double.parseDouble(a[2]) && p.getY() <= Double.parseDouble(a[3]);
            boolean free = p.level().getBlockState(p.blockPosition()).isAir() && p.level().getBlockState(p.blockPosition().above()).isAir();
            return ol1v3.comparator.api.Checks.result(Math.hypot(dx, dz) < 5 && height && free && !p.level().getBlockState(p.blockPosition().below()).isAir(), "at " + p.blockPosition() + " on " + p.level().getBlockState(p.blockPosition().below()));
        });
        ol1v3.comparator.api.Checks.register("ink_none", () -> {
            for (var line : java.util.List.copyOf(ClientMap.INK)) ClientMap.erase(line);
            return ol1v3.comparator.api.Checks.result(ClientMap.INK.isEmpty(), "rubbed out");
        });
        ol1v3.comparator.api.Checks.register("ink_rub", () -> {
            if (ClientMap.INK.isEmpty()) return ol1v3.comparator.api.Checks.result(false, "no ink");
            ClientMap.erase(ClientMap.INK.get(ClientMap.INK.size() - 1));
            return ol1v3.comparator.api.Checks.result(true, ClientMap.INK.size() + " lines left");
        });

        // java other_maps: waypoints as Xaero's and JourneyMap write them, read, taken over as pins, and not offered twice
        ol1v3.comparator.api.Checks.register("other_maps", () -> {
            Minecraft mc = Minecraft.getInstance();
            var game = mc.gameDirectory.toPath();
            String world = mc.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
            var xaero = game.resolve("xaero/minimap").resolve(world).resolve("dim%0");
            var journey = game.resolve("journeymap/data/sp").resolve(world).resolve("waypoints");
            java.util.List<java.nio.file.Path> made = java.util.List.of(xaero.resolve("mw$default_1.txt"), journey.resolve("WaypointData.dat"), journey.resolve("Old_1.json"));
            try {
                for (var pin : ClientMap.pins)
                    if (java.util.List.of(-40, 61, 120, -5).contains(pin.x()) && java.util.List.of(33, -75, 44, -90).contains(pin.z()))
                        ClientMap.send(ol1v3.landsyn.net.Msg.build(ol1v3.landsyn.net.Msg.C_REMOVE_PIN, out -> out.writeInt(pin.id())));
                ClientMap.pins = java.util.List.of();
                java.nio.file.Files.createDirectories(xaero);
                java.nio.file.Files.createDirectories(journey);
                java.nio.file.Files.writeString(made.get(0), """
                    #
                    #waypoint:name:initials:x:y:z:color:disabled:type:set:rotate_on_tp:tp_yaw:visibility_type:destination
                    #
                    waypoint:Home§§ the old one:H:-40:70:33:3:false:0:gui.xaero_default:false:0:0:false
                    waypoint:Deep Cave:D:61:12:-75:3:false:0:gui.xaero_default:false:0:0:false
                    waypoint:gui.xaero_deathpoint:D:-84:54:-45:0:false:1:gui.xaero_default:false:0:1:true
                    """);
                var all = new net.minecraft.nbt.CompoundTag();
                var points = new net.minecraft.nbt.CompoundTag();
                for (String where : new String[] {"minecraft:overworld", "minecraft:the_nether"}) {
                    var w = new net.minecraft.nbt.CompoundTag();
                    var pos = new net.minecraft.nbt.CompoundTag();
                    pos.putInt("x", 120);
                    pos.putInt("z", 44);
                    pos.putString("dimension", where);
                    w.put("pos", pos);
                    w.putString("name", "Farm in " + where);
                    w.putString("groupId", "journeymap_default");
                    points.put(where, w);
                }
                all.put("waypoints", points);
                try (var out = new java.io.DataOutputStream(java.nio.file.Files.newOutputStream(made.get(1)))) {
                    net.minecraft.nbt.NbtIo.write(all, out);
                }
                java.nio.file.Files.writeString(made.get(2), "{\"name\":\"Tower\",\"x\":-5,\"y\":63,\"z\":-90,\"type\":\"Normal\",\"dimensions\":[\"minecraft:overworld\"]}");
                var found = ol1v3.landsyn.client.OtherMaps.find();
                boolean names = found.stream().map(w -> w.name()).toList().containsAll(java.util.List.of("Home: the old one", "Deep Cave", "Farm in minecraft:overworld", "Tower"));
                return ol1v3.comparator.api.Checks.result(names && found.size() == 4, "found " + found);
            } catch (Exception e) {
                return ol1v3.comparator.api.Checks.result(false, e.toString());
            }
        });
        ol1v3.comparator.api.Checks.register("other_maps_take", () -> ol1v3.comparator.api.Checks.result(ol1v3.landsyn.client.OtherMaps.take() == 4, "taken"));
        ol1v3.comparator.api.Checks.register("other_maps_taken", () -> {
            boolean pins = ClientMap.pins.stream().anyMatch(p -> p.label().equals("Deep Cave") && p.x() == 61 && p.z() == -75);
            int left = ol1v3.landsyn.client.OtherMaps.find().size();
            try {
                Minecraft mc = Minecraft.getInstance();
                String world = mc.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
                var game = mc.gameDirectory.toPath();
                java.nio.file.Files.deleteIfExists(game.resolve("xaero/minimap").resolve(world).resolve("dim%0/mw$default_1.txt"));
                java.nio.file.Files.deleteIfExists(game.resolve("journeymap/data/sp").resolve(world).resolve("waypoints/WaypointData.dat"));
                java.nio.file.Files.deleteIfExists(game.resolve("journeymap/data/sp").resolve(world).resolve("waypoints/Old_1.json"));
            } catch (Exception e) {
                return ol1v3.comparator.api.Checks.result(false, e.toString());
            }
            return ol1v3.comparator.api.Checks.result(pins && left == 0, "pins there: " + pins + ", still offered: " + left);
        });

        // java regions_on: claims and a territory through the API, and a client's overlay
        ol1v3.comparator.api.Checks.register("regions_on", () -> {
            java.util.List<net.minecraft.world.level.ChunkPos> claim = new java.util.ArrayList<>(), lake = new java.util.ArrayList<>();
            for (int z = -9; z < 4; z++) for (int x = 3; x < 16; x++) if (Math.hypot(x - 9, z + 3) < 6.4 && !(x > 8 && x < 11 && z > -5 && z < -2)) claim.add(new net.minecraft.world.level.ChunkPos(x, z));
            for (int z = 4; z < 7; z++) for (int x = -9; x < -3; x++) lake.add(new net.minecraft.world.level.ChunkPos(x, z));
            var regions = java.util.List.of(
                ol1v3.landsyn.api.MapRegion.chunks("test:claim", "Olive Reach", 0xB03A2E, claim),
                ol1v3.landsyn.api.MapRegion.chunks("test:lake", "The Fishers", 0x2E6FA0, lake),
                ol1v3.landsyn.api.MapRegion.outline("test:land", "Northmark", 0x7A5BA6, -260, -40, -60, -60, -30, -210, -190, -260));
            ol1v3.landsyn.api.LandsynApi.addRegions((player, level) -> level.dimension() == net.minecraft.world.level.Level.OVERWORLD ? regions : java.util.List.of());
            ol1v3.landsyn.api.client.LandsynClientApi.addOverlay(map -> map.line(0x2F6B3A, 3, -120, 120, -40, 60, 30, 90, 90, 60));
            return ol1v3.comparator.api.Checks.result(true, "regions offered");
        });
        ol1v3.comparator.api.Checks.registerWithArgument("regions", arg -> ol1v3.comparator.api.Checks.result(
            ClientMap.REGIONS.size() == Integer.parseInt(arg.trim()), ClientMap.REGIONS.size() + " regions, outlines " + ClientMap.REGIONS.stream().map(r -> r.outlines().size()).toList()));

        // java strict yes|no: everything a pack can ask for; java carries yes|no: whether the map may be opened
        ol1v3.comparator.api.Checks.registerWithArgument("strict", arg -> {
            ol1v3.landsyn.MapConfig.rules = arg.trim().equals("yes") ? new ol1v3.landsyn.MapConfig.Rules("#minecraft:compasses", false, false, false, false) : ol1v3.landsyn.MapConfig.Rules.NONE;
            ClientMap.sendHello();
            return ol1v3.comparator.api.Checks.result(true, "rules " + ol1v3.landsyn.MapConfig.rules);
        });
        ol1v3.comparator.api.Checks.registerWithArgument("carries", arg -> {
            boolean may = ol1v3.landsyn.client.MapKey.carriesMap(Minecraft.getInstance().player);
            return ol1v3.comparator.api.Checks.result(may == arg.trim().equals("yes"), "may open: " + may + ", " + ClientMap.rules() + ", dive possible: " + Dive.possible());
        });

        ol1v3.comparator.api.Checks.register("close_map", () -> {
            boolean open = Minecraft.getInstance().gui.screen() instanceof MapScreen;
            if (open) Minecraft.getInstance().gui.screen().onClose();
            return ol1v3.comparator.api.Checks.result(open, "map told to close, diving: " + Dive.running());
        });

        // the map's key, as pressed while the map is open
        ol1v3.comparator.api.Checks.register("map_key", () -> {
            boolean open = Minecraft.getInstance().gui.screen() instanceof MapScreen;
            var key = com.mojang.blaze3d.platform.InputConstants.getKey(ol1v3.landsyn.client.MapKey.KEY.saveString());
            if (open) Minecraft.getInstance().gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(key.getValue(), 0, 0, false));
            return ol1v3.comparator.api.Checks.result(open, "map key pressed, diving: " + Dive.running());
        });

        // crosses off the first pin, writes a note, pings, and tells two rumours
        ol1v3.comparator.api.Checks.register("map_extras", () -> {
            if (ClientMap.pins.isEmpty()) return ol1v3.comparator.api.Checks.result(false, "no pins");
            int id = ClientMap.pins.get(0).id();
            if (!ClientMap.pins.get(0).crossed()) ClientMap.send(Msg.build(Msg.C_CROSS_PIN, out -> out.writeInt(id)));
            ClientMap.send(Msg.build(Msg.C_ADD_PIN, out -> {
                out.writeInt(40);
                out.writeInt(-40);
                out.writeByte(PinType.NOTE.ordinal());
                out.writeUTF("good fishing here");
            }));
            MapScreen.ping(-60, 90);
            var server = Minecraft.getInstance().getSingleplayerServer();
            server.execute(() -> {
                for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                    LandsynApi.addRumour(player, "test:altar", player.level(), 420, -260, "structure/minecraft:stronghold", "The Elder");
                    Discoveries.tell(player);
                }
            });
            return ol1v3.comparator.api.Checks.result(true, "crossed a pin, wrote a note, pinged");
        });

        ol1v3.comparator.api.Checks.register("map_extras_arrived", () -> {
            boolean crossed = ClientMap.pins.stream().anyMatch(p -> p.crossed());
            boolean note = ClientMap.pins.stream().anyMatch(p -> PinType.of(p.type()) == PinType.NOTE);
            return ol1v3.comparator.api.Checks.result(crossed && note && !ClientMap.PINGS.isEmpty() && !ClientMap.rumours.isEmpty(),
                "crossed " + crossed + ", note " + note + ", pings " + ClientMap.PINGS.size() + ", rumours " + ClientMap.rumours
                    + ", landmarks " + ClientMap.landmarks + ", grave " + ClientMap.grave + ", mooring " + ClientMap.mooring + ", seen from afar " + ClientMap.GLIMPSES.size());
        });

        // java map_marker grave|mooring|glimpses|structure yes|no
        ol1v3.comparator.api.Checks.registerWithArgument("map_marker", arg -> {
            String[] p = arg.trim().split("\\s+");
            boolean there = switch (p[0]) {
                case "grave" -> ClientMap.grave != null;
                case "mooring" -> ClientMap.mooring != null;
                case "glimpses" -> !ClientMap.GLIMPSES.isEmpty();
                default -> ClientMap.landmarks.stream().anyMatch(l -> l.icon().startsWith("structure/"));
            };
            return ol1v3.comparator.api.Checks.result(there == p[1].equals("yes"), p[0] + " on the map: " + there);
        });

        // a player saved dead (a test that ended over the void) comes back to life before the next script goes on
        ol1v3.comparator.api.Checks.register("respawn", () -> {
            var player = Minecraft.getInstance().player;
            boolean dead = player.isDeadOrDying();
            if (dead) {
                player.respawn();
                Minecraft.getInstance().gui.setScreen(null);
            }
            return ol1v3.comparator.api.Checks.result(true, dead ? "was dead, respawned" : "alive");
        });

        // java go_to_structure <id>: the player flies to the nearest one in their dimension (for screenshots of its sketch)
        ol1v3.comparator.api.Checks.registerWithArgument("go_to_structure", arg -> {
            var server = Minecraft.getInstance().getSingleplayerServer();
            var found = new java.util.concurrent.CompletableFuture<String>();
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.STRUCTURE, Identifier.parse(arg.trim()));
                //? if >=26.1 {
                var level = player.level();
                var holder = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getOrThrow(key);
                //?} else {
                /*var level = player.serverLevel();
                var holder = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getHolderOrThrow(key);
                *///?}
                var near = level.getChunkSource().getGenerator().findNearestMapStructure(level, net.minecraft.core.HolderSet.direct(holder), player.blockPosition(), 100, false);
                if (near == null) { found.complete(null); return; }
                var at = near.getFirst();
                //? if >=26.1 {
                player.teleportTo(level, at.getX() + 0.5, 140, at.getZ() + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(), true);
                //?} else {
                /*player.teleportTo(level, at.getX() + 0.5, 140, at.getZ() + 0.5, player.getYRot(), player.getXRot());
                *///?}
                found.complete(at.getX() + " " + at.getZ());
            });
            try {
                String where = found.get(60, java.util.concurrent.TimeUnit.SECONDS);
                return ol1v3.comparator.api.Checks.result(where != null, arg.trim() + " at " + where);
            } catch (Exception e) {
                return ol1v3.comparator.api.Checks.result(false, e.toString());
            }
        });

        // a finished trade with a wandering trader tells of a place (check with map_rumours)
        ol1v3.comparator.api.Checks.register("trade", () -> {
            var server = Minecraft.getInstance().getSingleplayerServer();
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                for (var rumour : java.util.List.copyOf(ol1v3.landsyn.server.ServerMaps.map(player).rumours)) LandsynApi.forgetRumour(player, rumour.id());
                var trader = net.minecraft.world.entity.EntityTypes.WANDERING_TRADER.create(player.level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                trader.setPos(player.position());
                trader.setTradingPlayer(player);
                var offer = new net.minecraft.world.item.trading.MerchantOffer(new net.minecraft.world.item.trading.ItemCost(net.minecraft.world.item.Items.EMERALD),
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK), 9, 1, 0);
                trader.notifyTrade(offer);
                trader.notifyTrade(offer); // only the first has a story
            });
            return ol1v3.comparator.api.Checks.result(true, "traded twice");
        });
        ol1v3.comparator.api.Checks.registerWithArgument("map_rumours", arg -> ol1v3.comparator.api.Checks.result(
            ClientMap.rumours.size() == Integer.parseInt(arg.trim()), "rumours " + ClientMap.rumours));

        // java old_map <file in the run folder>: a map saved by an older version still reads
        ol1v3.comparator.api.Checks.registerWithArgument("old_map", arg -> {
            try (var in = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.util.zip.GZIPInputStream(
                new java.io.FileInputStream(new java.io.File(Minecraft.getInstance().gameDirectory, arg.trim())))))) {
                var map = ol1v3.landsyn.server.PlayerMap.read(in);
                int chunks = map.area("minecraft:overworld").chunks.size();
                return ol1v3.comparator.api.Checks.result(chunks > 0, chunks + " chunks, " + map.pins("minecraft:overworld").size() + " pins, " + map.landmarks.size() + " landmarks");
            } catch (Exception e) {
                return ol1v3.comparator.api.Checks.result(false, e.toString());
            }
        });

        // how long the generator takes to say how high the land is, and how right it is
        ol1v3.comparator.api.Checks.register("height_speed", () -> {
            var level = Minecraft.getInstance().getSingleplayerServer().overworld();
            var generator = level.getChunkSource().getGenerator();
            var random = level.getChunkSource().randomState();
            var type = net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG;
            StringBuilder text = new StringBuilder();
            for (int round = 0; round < 3; round++) {
                long start = System.nanoTime();
                for (int i = 0; i < 1000; i++) generator.getFirstOccupiedHeight(20000 + round * 9000 + i * 8 % 400, (i / 50) * 8, type, level, random);
                text.append((System.nanoTime() - start) / 1000 / 1000).append(" us a column, ");
            }
            var player = Minecraft.getInstance().player;
            int n = 0, off = 0, worst = 0;
            for (int i = 0; i < 400; i++) {
                int x = player.getBlockX() + (i % 20 - 10) * 8, z = player.getBlockZ() + (i / 20 - 10) * 8;
                var chunk = level.getServer().submit(() -> level.getChunkSource().getChunkNow(x >> 4, z >> 4)).join();
                if (chunk == null) continue;
                int real = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
                int d = Math.abs(real - generator.getFirstOccupiedHeight(x, z, type, level, random));
                n++;
                off += d;
                worst = Math.max(worst, d);
            }
            return ol1v3.comparator.api.Checks.result(true, text + "off by " + off / (float) n + " blocks on average, at most " + worst + ", of " + n);
        });

        ol1v3.comparator.api.Checks.register("map_state", () -> ol1v3.comparator.api.Checks.result(
            Minecraft.getInstance().gui.screen() instanceof MapScreen, Minecraft.getInstance().gui.screen() instanceof MapScreen map ? map.debugState().toString() : "no map"));

        ol1v3.comparator.api.Checks.register("map_export", () -> {
            java.io.File[] old = new java.io.File(Minecraft.getInstance().gameDirectory, "screenshots").listFiles((d, n) -> n.startsWith("map_"));
            if (old != null) for (java.io.File file : old) file.delete();
            MapExport.start();
            return ol1v3.comparator.api.Checks.result(true, "saving the map");
        });
        ol1v3.comparator.api.Checks.register("map_exported", () -> {
            java.io.File[] files = new java.io.File(Minecraft.getInstance().gameDirectory, "screenshots").listFiles((d, n) -> n.startsWith("map_"));
            return ol1v3.comparator.api.Checks.result(!MapExport.working() && files != null && files.length > 0, "pictures: " + java.util.Arrays.toString(files));
        });

        // java map_local yes|no: whether this client keeps the map itself
        ol1v3.comparator.api.Checks.registerWithArgument("map_local", arg -> {
            boolean local = ol1v3.landsyn.client.LocalMap.running();
            return ol1v3.comparator.api.Checks.result(local == arg.trim().equals("yes") && ClientMap.serverHasMod != local, "kept here: " + local + ", by the server: " + ClientMap.serverHasMod);
        });
        ol1v3.comparator.api.Checks.register("add_test_pins", () -> {
            for (int i = 0; i < 4; i++) {
                int type = i;
                ClientMap.send(Msg.build(Msg.C_ADD_PIN, out -> {
                    out.writeInt(type * 60 - 60);
                    out.writeInt(40);
                    out.writeByte(type);
                    out.writeUTF("Pin " + type);
                }));
            }
            return ol1v3.comparator.api.Checks.result(true, "asked for 4 pins");
        });
        // java local_saved <chunks>: saves the client's own map and reads the file back
        ol1v3.comparator.api.Checks.registerWithArgument("local_saved", arg -> {
            ol1v3.landsyn.client.LocalMap.save(false);
            var file = ol1v3.landsyn.client.LocalMap.file();
            var map = ol1v3.landsyn.server.PlayerMap.load(file);
            int chunks = map.area(ClientMap.dimension).chunks.size();
            return ol1v3.comparator.api.Checks.result(chunks >= Integer.parseInt(arg.trim()), file + ": " + chunks + " chunks, " + map.pins(ClientMap.dimension).size() + " pins");
        });

        // moves and renames the first pin, and follows it
        ol1v3.comparator.api.Checks.register("pin_edit", () -> {
            var pin = ClientMap.pins.get(0);
            ClientMap.send(Msg.build(Msg.C_EDIT_PIN, out -> {
                out.writeInt(pin.id());
                out.writeInt(pin.x() + 30);
                out.writeInt(pin.z() + 20);
                out.writeUTF("Moved Camp");
            }));
            ClientMap.send(Msg.build(Msg.C_TRACK_PIN, out -> out.writeInt(pin.id())));
            return ol1v3.comparator.api.Checks.result(true, "asked to move " + pin);
        });
        // java unfollow: no pin followed
        ol1v3.comparator.api.Checks.register("unfollow", () -> {
            ClientMap.send(Msg.build(Msg.C_TRACK_PIN, out -> out.writeInt(0)));
            return ol1v3.comparator.api.Checks.result(true, "asked to follow nothing");
        });
        // java compass_target <spawn|pin>: where a compass without a lodestone points (before the locator bar)
        ol1v3.comparator.api.Checks.registerWithArgument("compass_target", arg -> {
            //? if <1.21.6 {
            /*var level = Minecraft.getInstance().level;
            var target = net.minecraft.world.item.CompassItem.getSpawnPosition(level);
            var pin = ClientMap.pins.stream().filter(p -> p.id() == ClientMap.tracked).findFirst().orElse(null);
            var spawn = level.getSharedSpawnPos();
            boolean ok = arg.trim().equals("pin")
                ? pin != null && target != null && target.pos().getX() == pin.x() && target.pos().getZ() == pin.z()
                : target != null && target.pos().getX() == spawn.getX() && target.pos().getZ() == spawn.getZ();
            return ol1v3.comparator.api.Checks.result(ok, "compass points to " + (target == null ? null : target.pos()) + ", followed " + pin + ", spawn " + spawn);
            *///?} else
            return ol1v3.comparator.api.Checks.result(true, "the locator bar shows the followed pin here");
        });
        ol1v3.comparator.api.Checks.register("pin_edited", () -> {
            var pin = ClientMap.pins.stream().filter(p -> p.id() == ClientMap.tracked).findFirst().orElse(null);
            boolean bar = Minecraft.getInstance().player.connection.getWaypointManager().hasWaypoints();
            return ol1v3.comparator.api.Checks.result(pin != null && pin.label().equals("Moved Camp") && bar, "followed " + pin + ", on the locator bar " + bar);
        });
        // java map_list <least results> [words]: opens the list with words typed in
        ol1v3.comparator.api.Checks.registerWithArgument("map_list", arg -> {
            String[] p = arg.trim().split("\\s+", 2);
            int found = ((MapScreen) Minecraft.getInstance().gui.screen()).debugOpen(p.length > 1 ? p[1] : "");
            return ol1v3.comparator.api.Checks.result(found >= Integer.parseInt(p[0]), "found " + found);
        });
        ol1v3.comparator.api.Checks.register("map_menu", () -> ol1v3.comparator.api.Checks.result(((MapScreen) Minecraft.getInstance().gui.screen()).debugOpen(null) == 1, "menu open"));
        // java map_place <part of an icon> <count>, among landmarks and rumours
        ol1v3.comparator.api.Checks.registerWithArgument("map_place", arg -> {
            String[] p = arg.trim().split("\\s+");
            long n = ClientMap.landmarks.stream().filter(l -> l.icon().contains(p[0])).count(), heard = ClientMap.rumours.stream().filter(l -> l.icon().contains(p[0])).count();
            return ol1v3.comparator.api.Checks.result(n + heard == Integer.parseInt(p[1]), p[0] + ": " + n + " known, " + heard + " heard of");
        });

        ol1v3.comparator.api.Checks.register("map_painted", () -> ol1v3.comparator.api.Checks.result(RegionCache.pending() == 0,
            "regions still to paint: " + RegionCache.pending() + ", chunks " + ClientMap.chunks().size()
                + ", pins " + ClientMap.pins.size() + ", landmarks " + ClientMap.landmarks.size()));
    }
}
