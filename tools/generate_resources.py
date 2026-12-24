"""Regenerate Warehouse Mod's recipes, pixel textures, and block/item models."""
from itertools import product
import json
from pathlib import Path
import struct
import zlib

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources"
ASSETS = ROOT / "assets/warehousemod"
DATA = ROOT / "data/warehousemod"
MOD = "warehousemod:"
FACES = ("up", "down", "north", "east", "south", "west")
ROTATIONS = {"north": 0, "east": 90, "south": 180, "west": 270}
COLORS = {
    "white": "e8e9df", "orange": "ed831f", "magenta": "c459ba", "light_blue": "63b9e2",
    "yellow": "f7ce39", "lime": "8bcf34", "pink": "e789a5", "gray": "565d65",
    "light_gray": "a3a5a0", "cyan": "268b9d", "purple": "8847ad", "blue": "465bb6",
    "brown": "855739", "green": "487b3e", "red": "c14335", "black": "252733",
}
PATTERNS = ("straight", "corner", "junction", "arrow", "crosswalk", "hazard")


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + "\n")


def rgba(value, alpha=255):
    return (*bytes.fromhex(value), alpha)


def shade(color, shift):
    return (*(max(0, min(255, channel + shift)) for channel in color[:3]), color[3])


def png(path, width, height, pixel):
    def chunk(name, data):
        body = name + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body))

    rows = b"".join(b"\x00" + b"".join(bytes(pixel(x, y)) for x in range(width)) for y in range(height))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n"
                     + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b""))


def metal(color, seam, vertical=False):
    primary, secondary = rgba(color), rgba(seam)

    def pixel(x, y):
        ridge = x if vertical else y
        if (x, y) in ((1, 1), (14, 1), (1, 14), (14, 14)):
            return shade(secondary, 37)
        if ridge % 4 == 0:
            return secondary
        return shade(primary, (x * 9 + y * 13) % 9 - 4 + (7 if ridge % 4 == 1 else 0))
    return pixel


def glass(x, y):
    if min(x, y, 15 - x, 15 - y) == 0:
        return rgba("628089")
    if x + y in (12, 13, 19):
        return rgba("d0eaf1", 126)
    return rgba("8ac7cd", 37)


def machine_face(name, scale_color, lit=False):
    base = metal(scale_color, "303942", True)

    def pixel(x, y):
        if name == "fuel_generator":
            if 2 <= x <= 13 and 5 <= y <= 13:
                if x in (2, 13) or y in (5, 13):
                    return rgba("262833")
                if 4 <= x <= 11 and 7 <= y <= 11:
                    if lit and y >= 9 and (x + 2 * y) % 4 != 0:
                        return rgba("ffbd4c" if y == 11 else "e76a29")
                    return rgba("504446" if y % 2 else "262833")
                return rgba("835848")
        elif name == "charging_dock":
            if 2 <= x <= 13 and 2 <= y <= 12:
                if 5 <= x <= 10 and (x, y) in {(8, 3), (7, 4), (6, 5), (7, 5), (8, 5), (9, 5),
                                                (8, 6), (7, 7), (6, 8)}:
                    return rgba("92f7d1" if lit else "629993")
                if y >= 10 and x in (5, 6, 9, 10):
                    return rgba("e8bc61")
                return rgba("243c4b")
        else:
            if 3 <= x <= 12 and 4 <= y <= 8:
                return rgba("c8eda4" if lit and y == 6 else "263749")
            if 6 <= x <= 9 and 10 <= y <= 13:
                return rgba("cc9c54" if y == 10 else "615340")
        return base(x, y)
    return pixel


def box(start, end, texture="surface", sides=FACES):
    return {"from": start, "to": end, "faces": {side: {"texture": "#" + texture} for side in sides}}


def model(name, boxes, texture, overlays=None, translucent=False):
    sprite = MOD + "block/" + texture
    textures = {"particle": sprite, "surface": {"sprite": sprite, "force_translucent": True} if translucent else sprite}
    textures.update({key: MOD + "block/" + value if isinstance(value, str) else value
                     for key, value in (overlays or {}).items()})
    write_json(ASSETS / f"models/block/{name}.json", {"textures": textures, "elements": boxes})


def state(name, *, variants=None, multipart=None):
    write_json(ASSETS / f"blockstates/{name}.json", {"multipart": multipart} if multipart else {"variants": variants})


def baked(name, x=0, y=0):
    output = {"model": MOD + "block/" + name}
    if x:
        output["x"] = x
    if y:
        output["y"] = y
    return output


def item(name, block_model=None, ink="8598a5", silhouette=None):
    path = MOD + ("block/" + block_model if block_model else "item/" + name)
    if not block_model:
        write_json(ASSETS / f"models/item/{name}.json",
                   {"parent": "minecraft:item/generated", "textures": {"layer0": MOD + "item/" + name}})
        color = rgba(ink)
        pixels = set(silhouette or {(x, y) for x in range(3, 13) for y in range(4, 12) if x + y != 7})

        def icon(x, y):
            if (x, y) not in pixels:
                return (0, 0, 0, 0)
            if any((x + dx, y + dy) not in pixels for dx, dy in ((0, 1), (0, -1), (-1, 0), (1, 0))):
                return shade(color, -35 if (x + y) % 3 else -22)
            return shade(color, (x * 3 - y * 7) % 24)
        png(ASSETS / f"textures/item/{name}.png", 16, 16, icon)
    else:
        block_item_model(name, block_model)
        path = MOD + "item/" + name
    write_json(ASSETS / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": path}})


def block_item_model(name, block_model):
    write_json(ASSETS / f"models/item/{name}.json", {"parent": MOD + "block/" + block_model,
               "display": {"gui": {"rotation": [30, 225, 0], "scale": [0.62, 0.62, 0.62]},
                           "ground": {"translation": [0, 3, 0], "scale": [0.35, 0.35, 0.35]},
                           "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.45, 0.45, 0.45]},
                           "thirdperson_righthand": {"translation": [0, 3, 1], "scale": [0.42, 0.42, 0.42]}}})
    return {"type": "minecraft:model", "model": MOD + "item/" + name}


def loot(name, entries):
    write_json(DATA / f"loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [{
        "condition": {"type": "minecraft:survives_explosion"}, "entries": entries, "rolls": 1
    }], "random_sequence": MOD + "blocks/" + name})


def simple_drop(name):
    loot(name, [{"type": "minecraft:item", "name": MOD + name}])


def condition(block, properties):
    return {"type": "minecraft:match_block", "blocks": MOD + block, "state": properties}


def recipe(name, ingredients=None, *, pattern=None, keys=None, count=1, unlock=None, result=None, components=None):
    shaped = pattern is not None
    output = {"id": MOD + (result or name), "count": count}
    if components:
        output["components"] = components
    definition = {"type": "minecraft:crafting_shaped" if shaped else "minecraft:crafting_shapeless", "result": output}
    definition.update({"pattern": pattern, "key": keys} if shaped else {"ingredients": ingredients})
    write_json(DATA / f"recipe/{name}.json", definition)
    material = unlock or (next(iter(keys.values())) if shaped else ingredients[0])
    write_json(DATA / f"advancement/recipes/{name}.json", {
        "parent": "minecraft:recipes/root",
        "criteria": {"has_material": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": material}]}},
                     "has_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipes": MOD + name}}},
        "requirements": [["has_material", "has_recipe"]],
        "rewards": {"recipes": [MOD + name]},
    })


STEEL = "steel"
PANEL = "corrugated"
EMPTY = "empty"
png(ASSETS / "textures/entity/equipment.png", 64, 64,
    lambda x, y: shade(rgba("eeeeee"), (x * 7 + y * 19) % 13 - 7))

for name, texture in {
    STEEL: metal("6e8392", "566879", True), PANEL: metal("9baab0", "708087", True),
    "roof": metal("4f6978", "365063", True), "deck": metal("677684", "788a99", True),
    "door": metal("c3c6bb", "637887"), "door_motor": metal("ce9b3d", "625639", True),
    "glass": glass, "racking": metal("3d6c93", "294762", True),
    "wood": metal("a77b4b", "795738"), "crate": metal("bf935f", "926942"),
    "bundle": metal("855d3a", "4d402a"), "strap": metal("535258", "2b2a2e"),
    "safety": lambda x, y: rgba("dfb329" if (x + y) % 9 < 5 else "33363c"),
    "empty": lambda x, y: (0, 0, 0, 0),
}.items():
    png(ASSETS / f"textures/block/{name}.png", 16, 16, texture)

beam = [box([3, 0, 3], [5, 16, 13]), box([11, 0, 3], [13, 16, 13]), box([5, 0, 7], [11, 16, 9])]
model("i_beam", beam, STEEL)
model("bolt_joint", [box([5, 11, 5], [11, 16, 11]), box([4, 12, 4], [12, 14, 12], "bolts")],
      STEEL, {"bolts": "deck"})
beam_parts = [{"when": {"axis": axis}, "apply": baked("i_beam", x, y)}
              for axis, x, y in (("y", 0, 0), ("x", 90, 90), ("z", 90, 0))]
for direction, x, y in (("up", 0, 0), ("down", 180, 0), ("south", 90, 0),
                        ("east", 90, 90), ("north", 90, 180), ("west", 90, 270)):
    beam_parts.append({"when": {direction: "true"}, "apply": baked("bolt_joint", x, y)})
state("i_beam", multipart=beam_parts)
item("i_beam", "i_beam")
simple_drop("i_beam")

vertical = [box([0, 0, 7], [16, 16, 9])]
panel_models = {
    "wall_panel": (vertical, PANEL), "window_panel": (vertical, "glass"),
    "personnel_surround": (vertical, "roof"), "roll_up_door": (vertical, "door"),
    "roof_panel": ([box([0, 13, 0], [16, 16, 16])], "roof"),
    "mezzanine_deck": ([box([0, 0, 0], [16, 16, 16])], "deck"),
    "ceiling_panel": ([box([0, 0, 0], [16, 3, 16])], "deck"),
}
for name, (boxes, texture) in panel_models.items():
    model(name, boxes, texture, translucent=name == "window_panel")
    item(name, name)

model(EMPTY, [], EMPTY)
bay_variants = {}
for panel, axis, opened, row, column in product(panel_models, "xyz", ("true", "false"), range(3), range(3)):
    texture = panel_models[panel][1]
    appearance = f"bay/{panel}_{row}{column}"
    left, right = (-8 if column == 0 else 0), (24 if column == 2 else 16)
    bottom, top = (-8 if row == 0 else 0), (24 if row == 2 else 16)
    if panel == "roll_up_door" and opened == "true":
        appearance = f"bay/open_door_{column}" if row == 2 else EMPTY
        if row == 2:
            model(appearance, [box([left, 13, 6], [right, top, 10])], "door_motor")
    elif panel in ("roof_panel", "mezzanine_deck", "ceiling_panel"):
        low = 13 if panel == "roof_panel" else 0
        high = 3 if panel == "ceiling_panel" else 16
        model(appearance, [box([left, low, bottom], [right, high, top])], texture)
    else:
        boxes = [box([left, bottom, 7], [right, top, 9])]
        if panel == "window_panel":
            glazed_left = 0 if column == 0 else left
            glazed_right = 16 if column == 2 else right
            glazed_bottom = 0 if row == 0 else bottom
            glazed_top = 16 if row == 2 else top
            boxes = [box([glazed_left, glazed_bottom, 7], [glazed_right, glazed_top, 9])]
            if left < glazed_left:
                boxes.append(box([left, bottom, 6.5], [glazed_left, top, 9.5], "frame"))
            if right > glazed_right:
                boxes.append(box([glazed_right, bottom, 6.5], [right, top, 9.5], "frame"))
            if bottom < glazed_bottom:
                boxes.append(box([glazed_left, bottom, 6.5], [glazed_right, glazed_bottom, 9.5], "frame"))
            if top > glazed_top:
                boxes.append(box([glazed_left, glazed_top, 6.5], [glazed_right, top, 9.5], "frame"))
        model(appearance, boxes, texture,
              {"frame": STEEL} if panel == "window_panel" else None, translucent=panel == "window_panel")
    bay_variants[f"axis={axis},column={column},open={opened},panel={panel},row={row}"] = baked(appearance, y=90 if axis == "x" else 0)
state("bay_part", variants=bay_variants)

personnel_variants = {}
for half, hinge, opened in product(("lower", "upper"), ("left", "right"), (False, True)):
    depth = 13 if opened else 7
    back = 16 if opened else 9
    name = f"personnel_door/{half}_{hinge}_{'open' if opened else 'closed'}"
    if half == "upper":
        elements = [box([0, 0, depth], [3, 16, back]), box([13, 0, depth], [16, 16, back]),
                    box([3, 0, depth], [13, 5, back]), box([3, 13, depth], [13, 16, back]),
                    box([3, 5, depth + 0.25], [13, 13, back - 0.25], "window")]
    else:
        handle = 12 if hinge == "left" else 2
        elements = [box([0, 0, depth], [16, 3, back], "kick_plate"), box([0, 3, depth], [16, 16, back]),
                    box([handle, 12, depth - 0.5], [handle + 2, 13, depth], "handle"),
                    box([handle, 12, back], [handle + 2, 13, back + 0.5], "handle")]
    model(name, elements, "roof", {"window": {"sprite": MOD + "block/glass", "force_translucent": True},
                                  "kick_plate": "deck", "handle": "door_motor"})
    for facing, angle in ROTATIONS.items():
        swing = (90 if hinge == "left" else -90) if opened else 0
        personnel_variants[f"facing={facing},half={half},hinge={hinge},open={str(opened).lower()}"] = baked(name, y=(angle + swing) % 360)
state("personnel_door", variants=personnel_variants)
item("personnel_door", ink="7d98a7", silhouette={(x, y) for x in range(4, 12) for y in range(1, 15)
     if y not in range(3, 7) or x in (4, 11)})
loot("personnel_door", [{"type": "minecraft:item", "name": MOD + "personnel_door",
      "condition": condition("personnel_door", {"half": "lower"})}])
for tag in ("doors", "mineable/pickaxe"):
    write_json(ROOT / f"data/minecraft/tags/block/{tag}.json", {"replace": False, "values": [MOD + "personnel_door"]})

slats = [box([0, 0, z], [16, 2, z + 3]) for z in (0, 4, 9, 13)]
posts = [box([x, 0, z], [x + 2, 16, z + 2]) for x, z in product((0, 14), repeat=2)]
model("rack_posts", posts, "racking")
model("rack_shelf", [box([0, 0, 0], [16, 2, 16])], "racking")
model("rack_item", posts + [box([0, y, 0], [16, y + 2, 16]) for y in (0, 7, 14)], "racking")
model("pallet", slats, "wood")
model("loaded_crate", [box([2, 2, 2], [14, 12, 14])], "crate")
model("loaded_bundle", [box([1, 2, 2], [15, 10, 14]),
      box([4, 2, 1.9], [5, 10.2, 14.1], "straps"), box([11, 2, 1.9], [12, 10.2, 14.1], "straps")],
      "bundle", {"straps": "strap"})
model("crate_item", [box([2, 0, 2], [14, 12, 14])], "crate")
loads = [
    {"when": {"load": "empty|crate|bundle"}, "apply": baked("pallet")},
    {"when": {"load": "crate"}, "apply": baked("loaded_crate")},
    {"when": {"load": "bundle"}, "apply": baked("loaded_bundle")},
]
model("wide_rack_shelf", [box([0, 0, 0], [16, 1, 16])], "racking")
model("wide_rack_left", [box([0, 0, z], [1, 16, z + 2]) for z in (0, 14)], "racking")
model("wide_rack_right", [box([15, 0, z], [16, 16, z + 2]) for z in (0, 14)], "racking")
model("shelf_pallet", [box([0, 1, z], [16, 3, z + 3]) for z in (0, 4, 9, 13)], "wood")
model("shelf_crate", [box([2, 3, 2], [14, 12, 14])], "crate")
model("shelf_bundle", [box([1, 3, 2], [15, 10, 14]),
      box([4, 3, 1.9], [5, 10.2, 14.1], "straps"), box([11, 3, 1.9], [12, 10.2, 14.1], "straps")],
      "bundle", {"straps": "strap"})
wide = "left|center|right"
rack_parts = [
    {"when": {"column": "legacy"}, "apply": baked("rack_posts")},
    {"when": {"section": "0|2|4", "column": "legacy"}, "apply": baked("rack_shelf")},
    {"when": {"column": wide}, "apply": baked("wide_rack_shelf")},
    {"when": {"load": "empty|crate|bundle", "column": wide}, "apply": baked("shelf_pallet")},
    {"when": {"load": "crate", "column": wide}, "apply": baked("shelf_crate")},
    {"when": {"load": "bundle", "column": wide}, "apply": baked("shelf_bundle")},
]
for load in loads:
    rack_parts.append({"when": {**load["when"], "column": "legacy"}, "apply": load["apply"]})
for side, facing in product(("left", "right"), ROTATIONS):
    rack_parts.append({"when": {"column": side, "facing": facing},
                       "apply": baked(f"wide_rack_{side}", y=ROTATIONS[facing])})
state("rack", multipart=rack_parts)
state("pallet", multipart=loads)
for name, item_model in (("pallet", "pallet"), ("rack", "rack_item"), ("crate", "crate_item")):
    item(name, item_model)

machine_colors = {"fuel_generator": "b8813d", "charging_dock": "4b778c",
                  "elevator_controller": "a68449", "call_station": "837b59"}
for name, color in machine_colors.items():
    for lit in (False, True):
        suffix = name + ("_lit" if lit else "")
        png(ASSETS / f"textures/block/{suffix}.png", 16, 16, machine_face(name, color, lit))
        faces = {side: {"texture": "#surface" if side != "south" else "#front"} for side in FACES}
        model(suffix, [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": faces}], STEEL, {"front": suffix})
    state(name, variants={f"facing={facing},lit={lit}": baked(name + ("_lit" if lit == "true" else ""), y=(angle + (180 if name in ("fuel_generator", "charging_dock") else 0)) % 360)
                          for facing, angle in ROTATIONS.items() for lit in ("true", "false")})
    item(name, name)
    simple_drop(name)

model("freight_platform", [box([0, 0, 0], [16, 16, 16])], "deck")
model("landing_gate", [box([0, y, 0], [16, y + 3, 2], "paint") for y in (1, 7, 13)]
      + [box([x, 0, 0], [x + 2, 16, 2]) for x in (1, 13)], STEEL, {"paint": "safety"})
state("freight_platform", variants={"": baked("freight_platform")})
state("landing_gate", variants={f"facing={facing},open={opened}":
      baked(EMPTY if opened == "true" else "landing_gate", y=angle)
      for facing, angle in ROTATIONS.items() for opened in ("true", "false")})

model("freight_frame_cage", [box([x, 0, 0], [x + 1.5, 16, 4]) for x in (0, 4.5, 10, 14.5)]
      + [box([0, y, 0], [16, y + 1.5, 4]) for y in (0, 14.5)], "racking")
model("freight_frame_gate", [box([0, y, 0], [16, y + 2, 3], "paint") for y in (2, 7, 12)]
      + [box([x, 0, 0], [x + 1.5, 16, 4]) for x in (0, 7.25, 14.5)], "racking", {"paint": "safety"})
model("freight_frame_plate", [box([0, 0, 0], [16, 1, 16])], "deck")
model("freight_frame_motor", [box([3, 8, 0], [13, 14, 4]), box([4, 10, 0], [12, 12, 1], "drive"),
      box([5, 0, 1], [6, 8, 2], "cable"), box([10, 0, 1], [11, 8, 2], "cable")],
      STEEL, {"drive": "safety", "cable": "strap"})
frame_parts = [{"when": {"deck": "true"}, "apply": baked("freight_frame_plate")}]
for facing, angle in ROTATIONS.items():
    frame_parts.append({"when": {"motor": "true", "facing": facing}, "apply": baked("freight_frame_motor", y=angle)})
    for landing, model_name in (("false", "freight_frame_cage"), ("true", "freight_frame_gate")):
        frame_parts.append({"when": {"profile": "wall|left|right", "facing": facing, "landing": landing, "open": "false"},
                            "apply": baked(model_name, y=angle)})
    for corner, rotation in (("left", -90), ("right", 90)):
        frame_parts.append({"when": {"profile": corner, "facing": facing},
                            "apply": baked("freight_frame_cage", y=(angle + rotation) % 360)})
for name in ("freight_frame", "freight_frame_root"):
    state(name, multipart=frame_parts)


model("shaft_enclosure", [box([0, 0, 0], [16, 16, 16])], "corrugated")
state("shaft_enclosure", variants={"": baked("shaft_enclosure")})
model("elevator_winch", [box([0, 0, 0], [16, 16, 16]),
      box([1, 3, -1], [4, 13, 0], "drive"), box([12, 3, -1], [15, 13, 0], "drive"),
      box([4, 5, -1], [12, 11, 0], "spool")], STEEL, {"drive": "safety", "spool": "strap"})
state("elevator_winch", variants={"": baked("elevator_winch")})
item("elevator_winch", "elevator_winch")
simple_drop("elevator_winch")
state("elevator_frame_base", variants={f"facing={facing},lit={lit}":
      baked("elevator_controller" + ("_lit" if lit == "true" else ""), y=angle)
      for facing, angle in ROTATIONS.items() for lit in ("true", "false")})
model("elevator_hoist", [box([0, 0, 0], [16, 2, 16]), box([2, 2, 3], [14, 10, 13]),
      box([3, 4, 1], [5, 8, 3], "paint"), box([11, 4, 1], [13, 8, 3], "paint"),
      box([5, -16, 7], [6, 2, 8], "cable"), box([10, -16, 8], [11, 2, 9], "cable")],
      STEEL, {"paint": "safety", "cable": "strap"})
state("elevator_hoist", variants={"": baked("elevator_hoist")})
model("elevator_frame", [box([x, 1, z], [x + 2, 15, z + 2]) for x, z in product((1, 13), repeat=2)]
      + [box([1, y, z], [15, y + 2, z + 2]) for y, z in product((1, 13), repeat=2)]
      + [box([x, y, 3], [x + 2, y + 2, 13], "paint") for x, y in product((1, 13), repeat=2)],
      STEEL, {"paint": "safety"})
item("elevator_frame", "elevator_frame")

png(ASSETS / "textures/block/high_bay_diffuser.png", 16, 16,
    lambda x, y: rgba("dcebed" if y in (4, 8, 12) else "fffbea"))
def light_chain(start, end):
    links = []
    for y in range(start, end, 3):
        top = min(y + 3, end)
        link = [box([6, y, 7], [7, top, 9], "chain"), box([9, y, 7], [10, top, 9], "chain"),
                box([7, y, 7], [9, y + 1, 9], "chain"), box([7, top - 1, 7], [9, top, 9], "chain")]
        if (y - 7) // 3 % 2:
            for bar in link:
                for point in (bar["from"], bar["to"]):
                    point[0], point[2] = point[2], point[0]
        links.extend(link)
    return links


model("high_bay_light", [box([1, 5, 3], [15, 7, 13]), box([2, 4, 4], [14, 5, 12], "led")] + light_chain(7, 16),
      STEEL, {"led": "high_bay_diffuser", "chain": "strap"})
light_parts = [{"apply": baked("high_bay_light")}]
for mount, extension in (("beam", 3), ("slab", 8), ("roof", 13)):
    name = f"high_bay_chain_{mount}"
    model(name, light_chain(16, 16 + extension), STEEL, {"chain": "strap"})
    light_parts.append({"when": {"mount": mount}, "apply": baked(name)})
state("high_bay_light", multipart=light_parts)
item("high_bay_light", "high_bay_light")
simple_drop("high_bay_light")


def marking(pattern, color):
    ink = rgba(color)

    def pixel(x, y):
        center = 6 <= x <= 9
        on = {
            "straight": center,
            "corner": (center and y <= 9) or (6 <= y <= 9 and x >= 6),
            "junction": center or (6 <= y <= 9 and x >= 8),
            "arrow": (center and 4 <= y <= 14) or (2 <= y <= 7 and abs(x - 7.5) <= y - 1),
            "crosswalk": x % 5 <= 2,
            "hazard": True,
        }[pattern]
        if not on:
            return (0, 0, 0, 0)
        if pattern == "hazard" and (x + y) % 10 < 5:
            return shade(rgba("30343c"), x % 3)
        return shade(ink, (x * 7 + y * 3) % 12 - 6)
    return pixel


for pattern in PATTERNS:
    cases = []
    for color, ink in COLORS.items():
        name = f"marking/{pattern}_{color}"
        png(ASSETS / f"textures/block/{name}.png", 16, 16, marking(pattern, ink))
        model(name, [box([0, 0, 0], [16, 0.2, 16], sides=("up", "down"))], name, translucent=True)
        display = block_item_model(name, name)
        cases.append({"when": color, "model": display})
    write_json(ASSETS / f"items/marking_{pattern}.json", {"model": {
        "type": "minecraft:select", "property": "minecraft:block_state", "block_state_property": "color",
        "fallback": {"type": "minecraft:model", "model": MOD + f"item/marking/{pattern}_yellow"}, "cases": cases
    }})

state("floor_marking", variants={f"color={color},facing={facing},pattern={pattern}":
      baked(f"marking/{pattern}_{color}", y=angle) for facing, angle in ROTATIONS.items()
      for pattern, color in product(PATTERNS, COLORS)})
loot("floor_marking", [{"type": "minecraft:item", "name": MOD + "marking_" + pattern,
     "condition": condition("floor_marking", {"pattern": pattern}),
     "modifier": {"type": "minecraft:copy_state", "block": MOD + "floor_marking", "properties": ["color"]}}
     for pattern in PATTERNS])

items = {
    "steel_sheet": ("b6c6d0", {(x, y) for x in range(3, 13) for y in range(4, 12) if 9 <= x + y <= 22}),
    "bolt": ("a6adad", {(x, y) for x in range(4, 12) for y in range(3, 14)
                         if (y <= 6 and 5 <= x <= 10) or (y > 6 and 7 <= x <= 8)}),
    "motor": ("a86d52", {(x, y) for x in range(2, 14) for y in range(3, 14)
                          if (4 <= x <= 11 and 5 <= y <= 11) or (6 <= x <= 9 and y in (3, 4, 12, 13))
                          or (x in (2, 3, 12, 13) and 7 <= y <= 9)}),
    "frame_planner": ("639ab8", {(x, y) for x in range(2, 14) for y in range(3, 13)
                                   if x in (2, 3, 12, 13) or y in (3, 4, 11, 12)
                                   or x in (6, 9) or y == 8}),
    "wrench": ("a5b1bd", {(x, y) for x in range(2, 15) for y in range(2, 15)
                           if 14 <= x + y <= 16 or (x >= 10 and y <= 6 and (x == 10 or y >= 5 or x == 14))}),
    "bundle_straps": ("d5ab61", {(x, y) for x in range(3, 13) for y in range(3, 13)
                                  if (y in (3, 4, 11, 12) and 5 <= x <= 10) or x in (3, 4, 11, 12) and 5 <= y <= 10}),
    "warehouse_guide": ("618691", {(x, y) for x in range(3, 13) for y in range(2, 14)
                                    if x > 4 or y > 3}),
    "pallet_jack": ("d77745", {(x, y) for x in range(2, 15) for y in range(3, 14)
                                if y in (11, 12) or x <= 5 or x in (8, 13) and y == 13}),
    "forklift": ("e3aa3b", {(x, y) for x in range(2, 15) for y in range(2, 14)
                             if (x < 9 and 8 <= y <= 12) or (x in (3, 8, 10) and 3 <= y <= 11)
                             or (y == 3 and x < 9) or (x >= 9 and y == 11) or (x in (3, 4, 7, 8) and y == 13)}),
    "compact_scissor_lift": ("e6b63d", {(x, y) for x in range(3, 13) for y in range(4, 14)
                                          if y in (6, 11, 12) or (y >= 7 and x in (y - 3, 16 - y))
                                          or (x in (3, 12) and y <= 6) or (x in (4, 10) and y == 13)}),
    "tall_scissor_lift": ("e68541", {(x, y) for x in range(3, 13) for y in range(1, 14)
                                       if y in (4, 11, 12) or x in (4 + y % 4, 11 - y % 4)
                                       or (x in (3, 12) and y <= 4) or (x in (4, 10) and y == 13)}),
}
for name, (ink, pixels) in items.items():
    item(name, ink=ink, silhouette=pixels)

iron, copper, plank = "minecraft:iron_ingot", "minecraft:copper_ingot", "#minecraft:planks"
sheet, beam_item, motor = MOD + "steel_sheet", MOD + "i_beam", MOD + "motor"
piston, redstone, panel = "minecraft:piston", "minecraft:redstone", MOD + "wall_panel"
recipe("steel_sheet", [iron], count=8)
recipe("bolt", [sheet], count=2)
recipe("i_beam", pattern=["III"], keys={"I": iron}, count=4)
recipe("frame_planner", ["minecraft:paper", sheet, MOD + "bolt"])
recipe("wrench", pattern=["I I", " S ", " S "], keys={"I": iron, "S": "minecraft:stick"})
recipe("wall_panel", pattern=["SS", "SS"], keys={"S": sheet}, count=2)
recipe("roof_panel", pattern=["SSS", " S "], keys={"S": sheet}, count=2)
recipe("window_panel", [sheet] * 2 + ["minecraft:glass_pane"] * 4)
recipe("personnel_surround", [panel])
recipe("personnel_door", pattern=["SS", "GS", "SS"],
       keys={"S": sheet, "G": "minecraft:glass_pane"}, count=2)
recipe("mezzanine_deck", [panel, plank, plank])
recipe("ceiling_panel", pattern=["SSS"], keys={"S": sheet}, count=2)
recipe("roll_up_door", [panel, piston, redstone])
recipe("pallet", pattern=["PPP"], keys={"P": plank}, count=2)
recipe("crate", pattern=["P P", "P P"], keys={"P": plank})
recipe("bundle_straps", ["minecraft:string"] * 2, count=2)
recipe("rack", [beam_item, beam_item, plank, plank])
recipe("motor", [iron, iron, copper, copper, redstone])
recipe("pallet_jack", [iron, iron, piston, plank, plank])
recipe("forklift", pattern=["IPI", "IMI", " P "], keys={"I": iron, "P": piston, "M": motor})
recipe("compact_scissor_lift", [iron, iron, iron, iron, piston, motor])
recipe("tall_scissor_lift", [MOD + "compact_scissor_lift", beam_item, beam_item, piston, piston])
recipe("fuel_generator", ["minecraft:furnace", motor, sheet, sheet])
recipe("charging_dock", [motor, sheet, sheet])
recipe("elevator_controller", [motor, piston, piston, MOD + "mezzanine_deck"])
recipe("call_station", [sheet, redstone])
recipe("elevator_winch", [motor, "minecraft:iron_chain", sheet, sheet])
recipe("elevator_frame", [motor, "minecraft:iron_chain", beam_item, beam_item, panel], count=2)
recipe("high_bay_light", ["minecraft:iron_chain", "minecraft:glass_pane", "minecraft:glowstone_dust", sheet], count=2)
recipe("warehouse_guide", ["minecraft:book", sheet, "minecraft:paper"])
for color in COLORS:
    recipe("markings_" + color, ["minecraft:paper", f"minecraft:{color}_dye"], count=8,
           result="marking_straight", components={"minecraft:block_state": {"color": color}})

write_json(DATA / "tags/item/bulk_materials.json",
           {"replace": False, "values": ["#minecraft:logs", "#minecraft:planks", "minecraft:stone", "minecraft:cobblestone"]})
names = {"i_beam": "Steel I-Beam", "steel_sheet": "Thin Steel Sheet", "bolt": "Steel Bolt",
         "personnel_surround": "Personnel Door Surround", "personnel_door": "Centered Personnel Door", "roll_up_door": "Roll-Up Door Kit",
         "crate": "Pallet Crate", "pallet": "Pallet", "rack": "Pallet Rack Bay",
         "warehouse_guide": "Warehouse Building Guide", "freight_platform": "Freight Platform",
         "call_station": "Elevator Call Station", "elevator_winch": "Freight Elevator Winch", "high_bay_light": "High-Bay LED Light",
         "elevator_frame": "Freight Elevator Frame Kit", "elevator_frame_base": "Prefab Freight Elevator", "elevator_hoist": "Elevator Motor and Cables",
         "freight_frame": "Freight Elevator Frame", "freight_frame_root": "Freight Elevator"}
lang = {"itemGroup.warehousemod.warehouse": "Warehouse Mod",
        "menu.warehousemod.fuel": "Fuel remaining",
        "menu.warehousemod.previous_floor": "Lower floor",
        "menu.warehousemod.next_floor": "Upper floor",
        "entity.warehousemod.equipment": "Warehouse Equipment",
        "key.category.warehousemod.equipment": "Warehouse Equipment",
        "key.warehousemod.raise": "Raise Equipment / Next Landing",
        "key.warehousemod.lower": "Lower Equipment / Previous Landing",
        "key.warehousemod.transfer": "Transfer Pallet",
        "menu.warehousemod.crate": "Pallet Crate",
        "menu.warehousemod.bundle": "Bulk Bundle"}
for name in {*items, *names, *machine_colors, *panel_models, *("marking_" + pattern for pattern in PATTERNS)}:
    lang["item.warehousemod." + name] = names.get(name, name.replace("_", " ").title())
for name in {"i_beam", "rack", "pallet", "bay_part", "floor_marking", "freight_platform", "landing_gate", "shaft_enclosure", "elevator_winch", "high_bay_light", "elevator_frame_base", "elevator_hoist", "personnel_door", "freight_frame", "freight_frame_root", *machine_colors}:
    lang["block.warehousemod." + name] = names.get(name, name.replace("_", " ").title())
for name, value in {
    "needs_bolt": "You need a steel bolt to join these beams.",
    "planner_wall": "Frame Planner set to wall. The bay extends up and to your right.",
    "planner_flat": "Frame Planner set to horizontal. The bay extends forward and to your right.",
    "planner_blocked": "Cannot build the frame at %s. Make room and check building permissions.",
    "planner_panel_blocked": "Clear the panel opening before placing the frame and panel together.",
    "planner_materials": "This bay needs %s steel beams and %s bolts in your inventory.",
    "planner_built": "Bay assembled using %s new beams and %s bolts.",
    "needs_bay": "This kit needs a clear, fully bolted 3×3 bay.",
    "door_unavailable": "Clear the doorway before closing it.",
    "rack_clearance": "Clear three blocks of height above solid flooring or a complete rack bay.",
    "elevator_frame_clearance": "Use the kit on the middle floor block of a clear 3-by-3 space, or on a parked freight frame with room above.",
    "charge": "%s / %s FE",
    "pack_unavailable": "Lower and unload the equipment before packing it.",
    "no_transfer": "Align the forks with an accessible pallet or empty shelf.",
    "controller_selected": "Elevator controller selected.",
    "station_linked": "Landing linked to the elevator.",
    "invalid_station": "Fit a winch below the controller and leave room for the enclosure and both gates. Link the lowest station first.",
    "elevator_unavailable": "The elevator needs a winch, two protected landings, a clear shaft, and enough FE.",
}.items():
    lang["message.warehousemod." + name] = value
write_json(ASSETS / "lang/en_us.json", dict(sorted(lang.items())))
