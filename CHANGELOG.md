# Changelog

## 1.0.0

- First release
- Painted world map on M that fills in as you explore, with 3D relief when zoomed in
- Pins, handwritten notes, ink drawing and a shared map with friends
- Nether and End maps, rumours from treasure maps, waypoint import from Xaero's and JourneyMap
- Works on servers without the mod

## 0.9.0

- The mod is now called Landsýn (id `landsyn`). Maps, pins, notes, ink, settings and the map key from Wayfarer Map are copied over the first time; the old files are left as they were.
- A map kept on your side for a server without the mod goes to the server when it adds the mod, instead of starting blank.
- A map file that can't be read (from a newer version, or damaged) is put aside under a new name, never written over, and you are told.
- When your version and the server's don't match, you're told so, and your map is kept on your side meanwhile.
- The map's handwriting has accented letters: ý, þ, ð, æ, ø, ß, å and more than a hundred others.
- Pin and place names on the map, and in a saved picture of it, are set in EB Garamond, a printer's serif to go with the parchment (SIL Open Font License, included).
- Before 1.21.6, where there is no locator bar, a compass in your hand points to the pin you follow.
- Now also for Minecraft 26.1.2 and 1.21.1 on Fabric and NeoForge, and 1.20.1 on Fabric and Forge.

## 0.8.0

- The zoomed-in 3D map is drawn by the graphics card: each piece of land and its trees are built once and kept there, instead of being rebuilt on every frame. About three times faster, with or without shaders.
- The world is no longer drawn behind the open map, which frees the time it took for the map itself. It comes back as soon as the map starts to close.

## 0.7.3

- The open map runs about three times faster with many notes and labels, and the zoomed-in 3D view makes far less garbage for the game to clean up.

## 0.7.2

- The Nether map stays flat when you zoom in: its floors and ledges made a jumble in 3D.

## 0.7.1

- In creative or spectator mode, right-click the land on the map and choose "Teleport here" to be put on the ground there (in the Nether, in the layer you are looking at).

## 0.7.0

- Draw on the map in ink (D, or the pen on the right): the line follows your hand smoothly, thins when you are quick and ends in a point. Right-click a line to rub it out, Ctrl+Z takes back the last one.
- If Xaero's Minimap or JourneyMap left waypoints for the same world, the list of places offers to add them as pins.
- Options for pack makers and servers in config/wayfarer_map.properties, all off by default: an item needed to open the map, no dive, no coordinates, no structures, no rumours, no drawing, no importing of waypoints.
- Other mods can show areas such as claims on the map, and draw on it themselves.

## 0.6.0

- The Nether can be mapped, in three layers: the lava shores, the middle caverns and the land under the roof. The map shows the one you are in, with what lies further down in the haze below it; click the three bars on the left to look at another.
- It is painted on burnt paper: lava glowing along its shores, solid rock in hatched ink, soul sand, basalt and fungus forests, and falling ash.
- /mapAll works there too.

## 0.5.0

- Works on servers that do not have the mod: your game then keeps the map itself, in the wayfarer_map folder, one for each server and world. Structures, rumours from traders, pings and other players need the mod on the server.

## 0.4.0

- Drag a pin to move it; right-click it to rename it, remove it, or follow it on the game's locator bar (one pin at a time).
- A list of all your places: find one by name and fly to it (F, or the button under the pins).
- The coordinates under the cursor and how far away they are, small in the corner.
- Treasure and explorer maps you carry are copied onto your map as rumours.
- Nether portals are sketched on the map, and disappear from it when they are broken.
- /mapAll for operators puts every generated chunk of a dimension, with its structures on the surface, on the map of everyone online.

## 0.3.2

- The clouds on the way to the map are lighter, come and go more slowly, and are real layers that turn and fall away with the land.
- Escape or the map key on the way turns the movement around from where it is, instead of cutting it off.

## 0.3.1

- Opening and closing the map is one continuous movement: the camera turns, rises and leans over all the way, and the map turns along with the world while it fades in.
- The camera no longer jumps when a tree gets in its way, and keeps out of trees on the way up.

## 0.3.0

- Opening the map, the camera swings round to the north and the map lies exactly on the land below you before the two draw back together.
- Mountains no longer end where you stopped exploring: their shape carries on as bare paper hills.

## 0.2.2

- Grass is green: the map painted the dirt under it. Maps you already have are repaired, and refined as you walk past places again.

## 0.2.1

- The dive is one smooth movement: the world and the map blend into each other through drifting clouds.
- Sharper steep slopes, and no more light specks along ridges.

## 0.2.0

- Zoom in and the land rises into painted relief; zoom further and you dive through the clouds back into the game.
- The map follows the weather and the time of day.
- Structures you walk into are sketched in ink; distant land is sketched in pencil.
- Traders and villagers tell you rumours of places.
- Handwritten notes, pins you can cross off, and pings for players who share their position.
- Markers for your last death and the boat or mount you left behind.
- Compass rose, scale bar, sea creatures, birds, chimney smoke and sounds.
- Press P to save the whole map as a picture.

## 0.1.0

- First version.
