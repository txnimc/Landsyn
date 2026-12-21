package ol1v3.wayfarermap.playtest;

import net.minecraft.client.Minecraft;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import ol1v3.comparator.api.Checks;
import ol1v3.wayfarermap.client.ClientMap;
import ol1v3.wayfarermap.data.ChunkKey;
import ol1v3.wayfarermap.net.Msg;

/** Checks for two clients on one dedicated server (dev/playtest/mp/mp.py). */
final class MpChecks {
    private MpChecks() {
    }

    static void register() {
        // java mp_step <holder> <n>: the "step" score of that holder is at least n (use with await)
        Checks.registerWithArgument("mp_step", arg -> {
            String[] p = arg.trim().split("\\s+");
            Minecraft mc = Minecraft.getInstance();
            Objective o = mc.level.getScoreboard().getObjective("step");
            ReadOnlyScoreInfo info = o == null ? null : mc.level.getScoreboard().getPlayerScoreInfo(ScoreHolder.forNameOnly(p[0]), o);
            int v = info == null ? -1 : info.value();
            return Checks.result(v >= Integer.parseInt(p[1]), p[0] + " step " + v);
        });
        // java mp_player <name>: that player is in this client's world
        Checks.registerWithArgument("mp_player", arg -> {
            boolean there = Minecraft.getInstance().level.players().stream().anyMatch(p -> p.getGameProfile().name().equals(arg.trim()));
            return Checks.result(there, arg.trim() + (there ? " here" : " not here"));
        });
        // java wm_sees <name> [no]: the map shows that player's arrow (or not)
        Checks.registerWithArgument("wm_sees", arg -> {
            String[] p = arg.trim().split("\\s+");
            boolean seen = ClientMap.players.stream().anyMatch(o -> o.name().equals(p[0]));
            return Checks.result(seen != (p.length > 1 && p[1].equals("no")), "arrows: " + ClientMap.players);
        });
        // java wm_visible <true|false>: the "Visible to other players" box, as the map screen sets it
        Checks.registerWithArgument("wm_visible", arg -> {
            boolean on = Boolean.parseBoolean(arg.trim());
            ClientMap.send(Msg.build(Msg.C_SET_VISIBLE, out -> out.writeBoolean(on)));
            return Checks.result(true, "asked for " + on);
        });
        Checks.registerWithArgument("wm_visible_is", arg -> Checks.result(ClientMap.visibleToOthers == Boolean.parseBoolean(arg.trim()),
            "visible " + ClientMap.visibleToOthers));
        // java wm_ping <x> <z>: a middle-click ripple there
        Checks.registerWithArgument("wm_ping", arg -> {
            String[] p = arg.trim().split("\\s+");
            float x = Float.parseFloat(p[0]), z = Float.parseFloat(p[1]);
            ClientMap.send(Msg.build(Msg.C_PING, out -> {
                out.writeFloat(x);
                out.writeFloat(z);
            }));
            return Checks.result(true, "pinged");
        });
        Checks.register("wm_pings_reset", () -> {
            ClientMap.PINGS.clear();
            return Checks.result(true, "forgot pings");
        });
        // java wm_pinged <name> [no]: a ripple from that player arrived (or none did)
        Checks.registerWithArgument("wm_pinged", arg -> {
            String[] p = arg.trim().split("\\s+");
            boolean got = ClientMap.PINGS.stream().anyMatch(o -> o.name().equals(p[0]));
            return Checks.result(got != (p.length > 1 && p[1].equals("no")), "pings: " + ClientMap.PINGS);
        });
        // java wm_knows <block x> <block z> [no]: that chunk is on this client's map
        Checks.registerWithArgument("wm_knows", arg -> {
            String[] p = arg.trim().split("\\s+");
            int x = Integer.parseInt(p[0]) >> 4, z = Integer.parseInt(p[1]) >> 4;
            boolean known = ClientMap.chunks().containsKey(ChunkKey.of(x, z));
            return Checks.result(known != (p.length > 2 && p[2].equals("no")), "chunk " + x + "," + z + " known " + known + ", " + ClientMap.chunks().size() + " in all");
        });
        // java wm_teleport <x> <z>: asks the server for "Teleport here" as a client would, whatever the game mode
        Checks.registerWithArgument("wm_teleport", arg -> {
            String[] p = arg.trim().split("\\s+");
            int x = Integer.parseInt(p[0]), z = Integer.parseInt(p[1]);
            ClientMap.send(Msg.build(Msg.C_TELEPORT, out -> {
                out.writeInt(x);
                out.writeInt(z);
                out.writeByte(0);
            }));
            return Checks.result(true, "asked");
        });
        // java wm_near <x> <z> [no]: the player is within 8 blocks of there (or not)
        Checks.registerWithArgument("wm_near", arg -> {
            String[] p = arg.trim().split("\\s+");
            var me = Minecraft.getInstance().player;
            boolean near = Math.hypot(me.getX() - Double.parseDouble(p[0]), me.getZ() - Double.parseDouble(p[1])) < 8;
            return Checks.result(near != (p.length > 2 && p[2].equals("no")), "at " + me.blockPosition().toShortString());
        });
    }
}
