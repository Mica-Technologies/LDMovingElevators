"""
The regression scenarios. Each takes the Game and returns a list of Checks; anything measured
rather than asserted goes into game.metrics.

Timings are generous where they guard liveness ("the car arrived at all") and tight where the
tightness is the point ("the door opened within a second of the cabin arriving"), so a slow
machine does not fail the suite but a real regression does.
"""
from pathlib import Path
import gzip
import time

import testsite as S
from harness import Check

DOOR_HOLD_SECONDS = 240 / 20      # doorAutoCloseTicks in the dev server's config
TRAVEL_TIMEOUT = 30


# --- small readers --------------------------------------------------------------------------------

def table(value):
    """MCMCP's profiles list rows as dicts in older builds and as {columns, rows} in newer ones."""
    if isinstance(value, dict) and "columns" in value:
        return [dict(zip(value["columns"], row)) for row in value["rows"]]
    return value


def cabin_at(game, car, floor):
    return game.block_id(*car.cabin_floor_center(floor)) == "minecraft:iron_block"


def door_open(game, car, floor):
    """Open only if every block of the doorway says so; None if they disagree."""
    states = [game.te(*cell).get("open") for cell in car.door_cells(floor)]
    if all(states):
        return True
    if not any(states):
        return False
    return None


def door_bindings(game, car, floor):
    return [(n.get("controllerX"), n.get("controllerY"))
            for n in (game.te(*cell) for cell in car.door_cells(floor))]


def wait_arrival(game, car, floor, timeout=TRAVEL_TIMEOUT):
    ok, secs = game.poll(lambda: cabin_at(game, car, floor), timeout)
    return ok, secs


def wait_departure(game, car, floor, timeout):
    ok, secs = game.poll(lambda: not cabin_at(game, car, floor), timeout, interval=0.1)
    return ok, secs


def press_call(game, car, floor, up):
    """Stand on the landing in front of the car's call panel and press up or down on it."""
    px, py, pz = car.call_panel(floor)
    game.teleport(px + 0.5, floor, 193.5, fly=False)
    game.wait_ticks(5)
    game.look_at(px + 0.5, py + (0.45 if up else 0.2), 195.876)
    game.use()


def press_controller(game, car, floor, where):
    """From inside the cabin, press the controller's top ('up'), middle ('call') or bottom ('down')."""
    height = {"up": 0.85, "call": 0.5, "down": 0.15}[where]
    game.look_at(car.cx + 0.5, floor + height, car.cz)
    game.use()


def send_car(game, car, floor, where, attempts=3):
    """Presses until the car leaves, so a click the client dropped is not mistaken for a fault in
    the elevator. Returns how many presses it took, or 0 if the car never left."""
    for attempt in range(1, attempts + 1):
        press_controller(game, car, floor, where)
        left, _ = wait_departure(game, car, floor, 1.5)
        if left:
            return attempt
    return 0


# --- scenarios ------------------------------------------------------------------------------------

def adoption(game):
    checks = []
    for car in S.CARS:
        for floor in S.FLOORS:
            got = door_bindings(game, car, floor)
            ok = all(b == (car.cx, floor) for b in got)
            checks.append(Check("adoption.%s@%d" % (car.name, floor), ok, str(got)))
    return checks


def idle(game):
    checks = [Check("idle.cabin.%s@%d" % (car.name, S.BOTTOM), cabin_at(game, car, S.BOTTOM)) for car in S.CARS]
    for car in S.CARS:
        for floor in S.FLOORS:
            checks.append(Check("idle.doors_shut.%s@%d" % (car.name, floor), door_open(game, car, floor) is False))
    return checks


def hall_call_and_doors(game):
    checks = []
    a = S.CAR_A
    press_call(game, a, 170, up=True)
    ok, secs = wait_arrival(game, a, 170)
    checks.append(Check("call.A_arrives_170", ok, "%.1fs" % secs))
    game.metrics["call.A_150_to_170_seconds"] = round(secs, 2)
    opened, secs = game.poll(lambda: door_open(game, a, 170), 3)
    checks.append(Check("call.door_A@170_opens_on_arrival", opened is True, "%.1fs" % secs))
    checks.append(Check("call.door_A@150_stays_shut", door_open(game, a, 150) is False))
    checks.append(Check("call.door_B@170_stays_shut", door_open(game, S.CAR_B, 170) is False))
    checks.append(Check("call.B_did_not_move", cabin_at(game, S.CAR_B, S.BOTTOM)))
    closed, secs = game.poll(lambda: door_open(game, a, 170) is False, DOOR_HOLD_SECONDS + 4)
    checks.append(Check("call.door_A@170_auto_closes", closed, "%.1fs" % secs))
    game.metrics["call.door_hold_seconds"] = round(secs, 2)

    # A hall call at the bottom while the car is away: the call panel's comparator lights while the
    # call is pending and goes out once the car has answered it.
    press_call(game, a, S.BOTTOM, up=True)
    lit, secs = game.poll(lambda: game.block(*S.COMPARATOR)["state"].get("powered") == "true", 3, 0.1)
    checks.append(Check("comparator.lights_on_hall_call", lit, "%.1fs" % secs))
    ok, _ = wait_arrival(game, a, S.BOTTOM)
    checks.append(Check("comparator.A_answers_call", ok))
    out, secs = game.poll(lambda: game.block(*S.COMPARATOR)["state"].get("powered") == "false", 3, 0.1)
    checks.append(Check("comparator.goes_out_when_served", out, "%.1fs" % secs))
    return checks


def obstruction(game):
    """The car is at the bottom with its doors open from the last call: stand in the doorway."""
    checks = []
    a = S.CAR_A
    opened, _ = game.poll(lambda: door_open(game, a, S.BOTTOM), 3)
    checks.append(Check("obstruct.precondition_door_open", opened is True))
    game.teleport(a.door_x[1] + 0.5, S.BOTTOM, a.door_z + 0.5, fly=False)
    time.sleep(DOOR_HOLD_SECONDS + 3)
    checks.append(Check("obstruct.held_open_while_standing_in_it", door_open(game, a, S.BOTTOM) is True))
    game.teleport(a.door_x[1] + 0.5, S.BOTTOM, 190.5, fly=False)
    closed, secs = game.poll(lambda: door_open(game, a, S.BOTTOM) is False, 4)
    checks.append(Check("obstruct.closes_once_clear", closed, "%.1fs" % secs))
    return checks


def redstone(game):
    """Car B's doors at 170 have no cabin, so only redstone can open them."""
    checks = []
    b = S.CAR_B
    torch_spot = (b.door_x[0], 171, 195)
    game.cmd("setblock %d %d %d minecraft:redstone_block" % torch_spot)
    opened, secs = game.poll(lambda: door_open(game, b, 170), 3, 0.1)
    checks.append(Check("redstone.opens_doorway_with_no_cabin", opened is True, "%.1fs" % secs))
    game.metrics["redstone.open_seconds"] = round(secs, 2)
    game.cmd("setblock %d %d %d minecraft:air" % torch_spot)
    closed, secs = game.poll(lambda: door_open(game, b, 170) is False, 3, 0.1)
    checks.append(Check("redstone.closes_when_removed", closed, "%.1fs" % secs))

    # Power arriving without a neighbour update: the direct block write MCMCP does. Picked up by the
    # periodic safety re-read rather than by neighborChanged, so it is allowed up to a few seconds.
    game.place([{"x": torch_spot[0], "y": torch_spot[1], "z": torch_spot[2], "block": "minecraft:redstone_block"}])
    opened, secs = game.poll(lambda: door_open(game, b, 170), 5, 0.1)
    checks.append(Check("redstone.direct_write_eventually_opens", opened is True, "%.1fs" % secs))
    game.place([{"x": torch_spot[0], "y": torch_spot[1], "z": torch_spot[2], "block": "minecraft:air"}])
    closed, secs = game.poll(lambda: door_open(game, b, 170) is False, 5, 0.1)
    checks.append(Check("redstone.direct_removal_eventually_closes", closed, "%.1fs" % secs))
    return checks


def rides(game):
    """A survival-mode rider in car A: up floor by floor to the top, then back down."""
    checks = []
    a = S.CAR_A
    x, _, z = a.stand_pos()
    if not cabin_at(game, a, S.BOTTOM):
        # Teleporting a survival player onto a cabin that is not there drops them down the shaft.
        return checks + [Check("ride.precondition_cabin_at_bottom", False)]
    game.cmd("clear " + game.player)
    game.cmd("gamemode 0 " + game.player)
    game.cmd("effect %s clear" % game.player)
    game.teleport(x, S.BOTTOM, z, yaw=0, pitch=0, fly=False)
    game.wait_ticks(20)
    route = [(S.FLOORS[i], S.FLOORS[i + 1], "up") for i in range(len(S.FLOORS) - 1)]
    route += [(S.FLOORS[i], S.FLOORS[i - 1], "down") for i in range(len(S.FLOORS) - 1, 0, -1)]
    for start, end, direction in route:
        label = "ride.%s_%d_to_%d" % (direction, start, end)
        presses = send_car(game, a, start, direction)
        departed = presses > 0
        game.metrics[label + ".presses"] = presses
        arrived, secs = wait_arrival(game, a, end)
        game.wait_ticks(10)
        st = game.player_state()
        pos = st["position"]
        in_cabin = (a.cabin_x[0] <= pos["x"] < a.cabin_x[1] + 1) and (a.cabin_z[0] <= pos["z"] < a.cabin_z[1] + 1)
        on_floor = abs(pos["y"] - end) < 0.2
        checks.append(Check(label + ".departed", departed))
        checks.append(Check(label + ".arrived", arrived, "%.1fs" % secs))
        checks.append(Check(label + ".rider_on_cabin_floor", in_cabin and on_floor,
                            "pos=(%.2f, %.2f, %.2f)" % (pos["x"], pos["y"], pos["z"])))
        checks.append(Check(label + ".rider_unhurt", st["health"] >= st["maxHealth"], "health=%s" % st["health"]))
        # Standing still on the floor once stopped: no bobbing through it and back. The client is
        # sampled because it is the client that bounced; the server kept correcting it.
        heights, grounded = set(), True
        t0 = time.time()
        while time.time() - t0 < 2:
            cs = game.client.call("client_player_state")
            heights.add(round(cs["position"]["y"], 4))
            grounded = grounded and bool(cs.get("onGround"))
        checks.append(Check(label + ".rider_settled_on_floor", heights == {float(end)} and grounded,
                            "heights=%s onGround=%s" % (sorted(heights)[:4], grounded)))
        game.metrics[label + ".seconds"] = round(secs, 2)
        opened, _ = game.poll(lambda: door_open(game, a, end), 3)
        checks.append(Check(label + ".doors_open_with_rider_inside", opened is True))
        if not (arrived and in_cabin and on_floor):
            # The rest of the route means nothing without a rider, and a rider who has fallen out
            # into the world below may drown while the suite waits on a car that never comes.
            checks.append(Check("ride.route_completed", False, "stopped after " + label))
            break
    game.cmd("gamemode 1 " + game.player)
    game.respawn_if_dead()
    game.cmd("effect %s instant_health 1 10" % game.player)
    return checks


def fire_recall_blocked(game):
    """Car A is paired to the fire panel with its top floor as the recall floor, and that floor is
    blocked. It must not move while blocked, and must go as soon as the block is cleared."""
    checks = []
    a = S.CAR_A
    panel = S.FIRE_PANEL
    # Pair: hold a linker already pointing at the panel and right-click the top controller from the
    # service ledge behind it.
    game.cmd("clear " + game.player)
    game.cmd("give %s movingelevators:alarm_linker 1 0 {alarmPanelPos:%dL}" % (game.player, S.block_pos_long(*panel)))
    game.cmd("gamemode 1 " + game.player)
    game.teleport(a.cx + 0.5, S.TOP, 202.5, fly=False)
    game.wait_ticks(10)
    game.client.call("client_select_slot", slot=0)
    game.look_at(a.cx + 0.5, S.TOP + 0.5, a.cz + 1)
    game.use()
    game.wait_ticks(10)

    blocker = (a.cx, S.TOP, 198)
    game.cmd("setblock %d %d %d minecraft:bedrock" % blocker)
    game.cmd("blockdata %d %d %d {a:1b}" % panel)
    time.sleep(5)
    checks.append(Check("recall.blocked_car_stays_put", cabin_at(game, a, S.BOTTOM)))
    checks.append(Check("recall.car_B_unaffected", cabin_at(game, S.CAR_B, S.BOTTOM)))

    tick = game.server.call("server_tick_stats")["last5s"]
    game.metrics["recall.blocked_tick_mean_ms"] = tick["meanMs"]
    game.metrics["recall.blocked_tick_max_ms"] = tick["maxMs"]

    game.cmd("setblock %d %d %d minecraft:air" % blocker)
    departed, secs = wait_departure(game, a, S.BOTTOM, 5)
    checks.append(Check("recall.departs_once_cleared", departed, "%.1fs" % secs))
    checks.append(Check("recall.departs_within_1.5s", departed and secs <= 1.5, "%.1fs" % secs))
    game.metrics["recall.departure_latency_seconds"] = round(secs, 2)
    arrived, _ = wait_arrival(game, a, S.TOP, 40)
    checks.append(Check("recall.arrives_at_recall_floor", arrived))
    opened, _ = game.poll(lambda: door_open(game, a, S.TOP), 5)
    checks.append(Check("recall.doors_open_at_recall_floor", opened is True))

    # Neither the buttons beside the car nor a redstone signal may take it away again.
    game.server.call("server_activate_block", x=a.cx, y=S.TOP, z=a.cz, face="north", hitY=0.1, settleTicks=20)
    checks.append(Check("recall.button_cannot_send_it_away", cabin_at(game, a, S.TOP)))
    game.poll(lambda: cabin_at(game, a, S.TOP), 40)
    game.cmd("setblock %d %d %d minecraft:redstone_block" % (a.cx, S.BOTTOM, a.cz + 1))
    game.wait_ticks(20)
    checks.append(Check("recall.redstone_cannot_send_it_away", cabin_at(game, a, S.TOP)))
    game.cmd("setblock %d %d %d minecraft:air" % (a.cx, S.BOTTOM, a.cz + 1))

    # End the alarm by removing the panel, which takes it out of CSM's registry.
    game.cmd("setblock %d %d %d minecraft:air" % panel)
    game.cmd("clear " + game.player)
    return checks


def screenshots(game):
    """Fixed views of every renderer, taken on a freshly built site so they can be diffed."""
    S.build(game)
    game.wait_ticks(60)
    b = S.CAR_B
    game.cmd("setblock %d %d %d minecraft:redstone_block" % (b.door_x[0], 161, 195))
    # Standing, not flying: flight eases the field of view in and out, which shifts every frame by
    # a pixel or two between runs and drowns any real difference in edge noise.
    game.teleport(-198.5, S.BOTTOM, 189.5, yaw=0, pitch=0, fly=False)
    game.wait_rendered()
    game.wait_ticks(60)
    views = {
        "landing_150": ((-198, 152.5, 189), (-199, 151, 196)),
        "doors_160": ((-198.5, 161.5, 191), (-198.5, 160.8, 196)),
        "lobby_and_bank_indicator": ((-197.5, 151.8, 193.2), (-197.5, 151.8, 196)),
        "remote_display_and_indicator": ((-203, 151.5, 192.5), (-203, 151.3, 196)),
        "inside_car_A": ((-199.5, 151.4, 197.3), (-199.8, 150.7, 200)),
        "car_panel": ((-199.6, 151.5, 197.4), (-200.5, 151.4, 198.6)),
    }
    for name, (eye, target) in views.items():
        game.screenshot(name, eye, target, fov=70)
    game.cmd("setblock %d %d %d minecraft:air" % (b.door_x[0], 161, 195))
    return []


def performance(game):
    """A district of 1,160 door blocks -- 290 real two-by-two doorways, half held open by redstone --
    measured on both sides."""
    # Doorways three blocks apart, so a doorway's walk never strays into its neighbour, and each
    # with its halves and leaves flagged as a placed doorway's are.
    blocks = []
    for z in range(160, 189):
        for k in range(10):
            x = -262 + 3 * k
            for right in (0, 1):
                for top in (0, 1):
                    blocks.append({"x": x + right, "y": S.BOTTOM + top, "z": z,
                                   "block": "movingelevators:elevator_door_block",
                                   "metadata": S.NORTH_HORIZONTAL | (4 if right else 0),
                                   "nbt": S.data("{top:%db}" % top)})
    game.place(blocks)
    a, b = (-262, S.BOTTOM, 160), (-233, S.BOTTOM + 1, 188)
    game.fill("minecraft:redstone_block", (-262, S.BOTTOM + 2, 160), (-248, S.BOTTOM + 2, 188), replace_only="minecraft:air")
    game.teleport(-247.5, S.BOTTOM + 8, 148.5, yaw=0, pitch=25, fly=True)
    game.wait_rendered()
    game.wait_ticks(400)
    m = game.metrics
    # Medians of three, because a single short sample of either side moves by a third between two
    # runs of the same build -- more than most of the changes this is meant to measure.
    work, p99, door, tick_mean = [], [], [], []
    for _ in range(3):
        frames = game.client.call("client_frame_stats", sample_seconds=8)["sampled"]
        work.append(frames["renderWork"]["meanMs"])
        p99.append(frames["renderWork"]["p99Ms"])
        ticking = game.server.call("server_profile_ticking", duration_seconds=8, top=3)
        doors = [t for t in table(ticking["tileEntities"]["byType"]) if t["block"] == "movingelevators:elevator_door_block"]
        door.append(doors[0]["totalMicros"] if doors else 0)
        tick_mean.append(game.server.call("server_tick_stats")["last5s"]["meanMs"])
    median = lambda xs: sorted(xs)[len(xs) // 2]
    m["perf.client.renderWork_mean_ms"] = median(work)
    m["perf.client.renderWork_p99_ms"] = median(p99)
    m["perf.server.door_micros_per_tick"] = median(door)
    m["perf.server.tick_mean_ms"] = median(tick_mean)
    sections = game.client.call("client_profile_sections", duration_seconds=8, min_percent=1, max_depth=5)
    m["perf.client.sections"] = sections if isinstance(sections, str) else str(sections)
    game.fill("minecraft:air", (-262, S.BOTTOM + 2, 160), (-248, S.BOTTOM + 2, 188), replace_only="minecraft:redstone_block")
    game.fill("minecraft:air", a, b, replace_only="movingelevators:elevator_door_block")
    return []





def panel_performance(game):
    """A wall of 80 landing and car panels bound to car A, within all of their draw distances, for the
    client's cost of drawing panels."""
    wall_z, x0, x1, y0 = 232, -240, -221, S.BOTTOM
    game.fill("minecraft:stonebrick", (x0, y0, wall_z), (x1, y0 + 3, wall_z))
    both = "[{x:%d,y:%d,z:200,facing:2},{x:%d,y:%d,z:200,facing:2}]" % (S.CAR_A.cx, S.BOTTOM, S.CAR_B.cx, S.BOTTOM)
    kinds = [("movingelevators:remote_call_panel_block", S.data(S.CAR_A.binding(S.BOTTOM))),
             ("movingelevators:remote_indicator_block", S.data(S.CAR_A.binding(S.BOTTOM))),
             ("movingelevators:bank_indicator_block", S.data("{bindings:%s}" % both)),
             ("movingelevators:bank_lobby_panel_block", S.data("{bindings:%s}" % both)),
             ("movingelevators:elevator_car_panel_block", S.data(S.CAR_A.binding(S.BOTTOM)))]
    blocks = []
    i = 0
    for y in range(y0, y0 + 4):
        for x in range(x0, x1 + 1):
            block, nbt = kinds[i % len(kinds)]
            blocks.append({"x": x, "y": y, "z": wall_z - 1, "block": block, "metadata": S.NORTH_HORIZONTAL, "nbt": nbt})
            i += 1
    game.place(blocks)
    # Standing on a slab of floor rather than flying, for the same reason as the main screenshots:
    # flight eases the field of view and shifts every frame.
    stand = (int((x0 + x1) / 2), y0 - 1, wall_z - 10)
    game.fill("minecraft:quartz_block", (stand[0] - 1, stand[1], stand[2] - 1), (stand[0] + 1, stand[1], stand[2] + 1))
    game.teleport(stand[0] + 0.5, y0, stand[2] + 0.5, yaw=0, pitch=-5, fly=False)
    game.wait_rendered()
    game.wait_ticks(200)
    work, sections = [], []
    for _ in range(3):
        work.append(game.client.call("client_frame_stats", sample_seconds=6)["sampled"]["renderWork"]["meanMs"])
        sections.append(game.client.call("client_profile_sections", duration_seconds=6, min_percent=1, max_depth=5))
    import re
    be = sorted(float(m.group(1)) for t in sections
                for m in [re.search(r"^\s*blockentities [0-9.]+% ([0-9.]+)ms", t if isinstance(t, str) else str(t), re.M)] if m)
    game.metrics["panels.client.renderWork_mean_ms"] = sorted(work)[1]
    game.metrics["panels.client.blockentities_ms"] = be[len(be) // 2] if be else None
    game.screenshot("panel_wall", ((x0 + x1) / 2 + 0.5, y0 + 2, wall_z - 6), ((x0 + x1) / 2 + 0.5, y0 + 1.5, wall_z))
    game.fill("minecraft:air", (x0, y0, wall_z - 1), (x1, y0 + 3, wall_z))
    game.teleport(-198.5, S.BOTTOM, 189.5, fly=False)
    game.fill("minecraft:air", (stand[0] - 1, stand[1], stand[2] - 1), (stand[0] + 1, stand[1], stand[2] + 1))
    return []



def moving_cabin_render(game):
    """A moving cabin is still drawn while it is in view.

    Shot from beside the shaft, part-way up a ride, without waiting for meshes to settle (the cabin
    would be gone by then). The cabin is grey and the sky behind it blue, so the check counts grey
    pixels in the shaft's column against the same view with the shaft empty."""
    from PIL import Image
    a = S.CAR_A
    checks = []
    if not cabin_at(game, a, S.BOTTOM):
        return [Check("cabin_render.precondition_cabin_at_bottom", False)]
    eye, target = (a.cx - 11.5, 158.6, 198.5), (a.cx + 0.5, 158.6, 198.5)
    game.teleport(-198.5, S.BOTTOM, 189.5, fly=False)
    empty = game.screenshot("live_shaft_empty", eye, target, fov=70)
    press_call(game, a, S.TOP, up=False)
    left, _ = wait_departure(game, a, S.BOTTOM, 5)
    checks.append(Check("cabin_render.car_departed", left))
    time.sleep(1.8)
    moving = game.screenshot("live_shaft_moving", eye, target, fov=70, settle_ms=0)
    wait_arrival(game, a, S.TOP, 30)

    def grey_share(path):
        img = Image.open(path).convert("RGB")
        w, h = img.size
        box = (int(w * 0.4), int(h * 0.2), int(w * 0.6), int(h * 0.95))
        pixels = img.crop(box).getdata()
        # Unsaturated and not near-white: the cabin's iron and stone, but neither a hazy sky nor a
        # cloud, both of which change between two shots of the same view.
        return sum(1 for r, g, b in pixels if max(r, g, b) - min(r, g, b) < 10 and max(r, g, b) < 235) / len(pixels)

    before, during = grey_share(empty), grey_share(moving)
    checks.append(Check("cabin_render.cabin_drawn_while_moving", during - before > 0.04,
                        "grey in the shaft column: %.1f%% empty, %.1f%% moving" % (before * 100, during * 100)))
    # Back to the bottom for whatever runs next.
    press_call(game, a, S.BOTTOM, up=True)
    wait_arrival(game, a, S.BOTTOM, 30)
    return checks


def close_stops(game):
    """Two stops three blocks apart with a cabin three high: every fixture and both leaves of each
    doorway serve their own landing, and a taller cabin is refused."""
    x, z, low, high = -300, 300, 100, 103
    box = ((-306, low - 3, 290), (-294, high + 6, 302))
    # The player keeps the site loaded and its doors ticking, as in city.
    game.teleport(x + 0.5, high + 8, z - 12.5, fly=True)
    game.wait_rendered(x, z, radius=32)
    game.fill("minecraft:air", *box)
    checks = []
    tall = game.cmd("elevator install %d %d north %d %d size 4 4 4 doors double" % (x, z, low, high))
    checks.append(Check("close_stops.tall_cabin_refused", not tall.get("succeeded") and game.block_id(x, low, z) == "minecraft:air",
                        tall.get("error", "")))
    # The cabin floor at the lower landing, and a wall either side of the doorway (x-1..x, z-5) for
    # the panels, which hang on its landing face at z-6 at head height.
    game.fill("minecraft:iron_block", (x - 2, low - 1, z - 4), (x + 1, low - 1, z - 1))
    for wall_x in (x - 2, x + 1):
        game.fill("minecraft:stone", (wall_x, low, z - 5), (wall_x, high + 2, z - 5))
    game.cmd("elevator install %d %d north %d %d size 4 4 3 doors double" % (x, z, low, high))
    for kind, px, landing in (("call", x + 1, low), ("indicator", x - 2, low), ("call", x + 1, high), ("indicator", x - 2, high)):
        reply = game.cmd("elevator panel %s %d %d %d" % (kind, px, landing + 1, z - 6))
        text = " ".join(reply.get("output", []) or [reply.get("error", "")])
        checks.append(Check("close_stops.%s_at_%d_serves_its_landing" % (kind, landing), ("at y=%d" % landing) in text, text[-160:]))
    game.server.call("server_activate_block", x=x, y=low, z=z, face="north", hitY=0.5, settleTicks=30)
    cells = [(cx, cy, z - 5) for cx in (x - 1, x) for cy in (low, low + 1)]
    states = [game.te(*cell).get("open") for cell in cells]
    checks.append(Check("close_stops.whole_lower_doorway_opens", all(states), str(states)))
    game.fill("minecraft:air", *box)
    return checks


def settled_doors(game):
    """Doors that have long had nothing to do must still notice everything that concerns them: their
    car arriving, and their elevator being taken out, rebuilt, or replaced by another one."""
    x, z, low, high = -300, 300, 100, 106
    box = ((-306, low - 3, 290), (-294, high + 6, 304))
    game.teleport(x + 0.5, high + 8, z - 12.5, fly=True)
    game.wait_rendered(x, z, radius=32)
    game.fill("minecraft:air", *box)
    checks = []
    if district(game, x, z, 1, 6, (low, high), "doors double") is None:
        return [Check("settled.built", False)]
    cells = {y: [(cx, cy, z - 4) for cx in range(x - 2, x + 3) for cy in (y, y + 1)
                 if game.block_id(cx, cy, z - 4) == "movingelevators:elevator_door_block"] for y in (low, high)}
    checks.append(Check("settled.doorways_whole", all(len(c) == 4 for c in cells.values()), str(cells)))
    doors = lambda y, field: [game.te(*cell).get(field) for cell in cells[y]]
    bound = lambda y, cz: all(b == cz for b in doors(y, "controllerZ"))

    def ride(name, y, other, cz):
        """Lets the doors settle, sends the car to y, and expects that landing's doors and no others."""
        game.wait_ticks(300)
        before = doors(low, "open") + doors(high, "open")
        checks.append(Check("settled.%s.shut_before" % name, not any(before), str(before)))
        game.cmd("setblock %d %d %d minecraft:redstone_block" % (x, y, cz + 1))
        opened, secs = game.poll(lambda: all(doors(y, "open")), 20)
        checks.append(Check("settled.%s.doors_open_on_arrival" % name, opened, "%.1fs" % secs))
        checks.append(Check("settled.%s.other_landing_stays_shut" % name, not any(doors(other, "open"))))
        game.cmd("setblock %d %d %d minecraft:air" % (x, y, cz + 1))
        closed, secs = game.poll(lambda: not any(doors(y, "open")), DOOR_HOLD_SECONDS + 4)
        checks.append(Check("settled.%s.doors_close_again" % name, closed, "%.1fs" % secs))

    ride("first_trip", high, low, z)

    for y in (low, high):
        game.cmd("setblock %d %d %d minecraft:air" % (x, y, z))
    game.wait_ticks(300)
    game.cmd("elevator install %d %d north %d %d size 3 3 3 doors none" % (x, z, low, high))
    ride("rebuilt", low, high, z)

    # Another elevator with its cabin in the same place, but its controllers one block further back.
    for y in (low, high):
        game.cmd("setblock %d %d %d minecraft:air" % (x, y, z))
    game.wait_ticks(300)
    reply = game.cmd("elevator install %d %d north %d %d size 3 3 3 offset 0 1 -1 doors none" % (x, z + 1, low, high))
    checks.append(Check("settled.replacement_installed", bool(reply.get("succeeded")), str(reply)[:160]))
    moved, secs = game.poll(lambda: bound(low, z + 1) and bound(high, z + 1), 4)
    checks.append(Check("settled.doors_adopt_the_replacement", moved, "%.1fs" % secs))
    ride("replaced", high, low, z + 1)
    game.fill("minecraft:air", *box)
    return checks


def reply_text(reply):
    return "\n".join(reply.get("output", []) or [reply.get("error", "")])


def commands(game):
    """What /elevator says and does about heights, hidden buttons and fire recall."""
    x, z, low, high = -300, 300, 100, 110
    box = ((-308, low - 3, 288), (-292, high + 6, 304))
    game.teleport(x + 0.5, high + 8, z - 12.5, fly=True)
    game.wait_rendered(x, z, radius=32)
    game.fill("minecraft:air", *box)
    checks = []

    def check(name, ok, detail=""):
        checks.append(Check("commands." + name, ok, str(detail)[-200:]))

    def clear():
        game.fill("minecraft:air", *box)
        game.wait_ticks(5)

    def heights(options):
        """The cabin floor and doorway heights an install says, and where its doors really are."""
        text = reply_text(game.cmd("elevator install %d %d north %d %d size 3 3 3 %s" % (x, z, low, high, options)))
        line = next((l for l in text.splitlines() if "Stop y=%d" % low in l), text)
        doors = [y for y in range(low - 2, low + 6) if game.block_id(x, y, z - 4) == "movingelevators:elevator_door_block"]
        return line, doors

    line, doors = heights("")
    check("install_stands_at_y_by_default", "block at y=99" in line and "stand at y=100" in line and doors == [100, 101], (line, doors))
    line, doors = heights("level floor")
    check("level_changes_an_existing_elevator", "block at y=100" in line and "stand at y=101" in line, line)
    line, doors = heights("")
    check("rerun_keeps_the_level", "block at y=100" in line, line)
    clear()
    line, doors = heights("level floor")
    check("level_floor_puts_floor_at_y", "block at y=100" in line and "stand at y=101" in line and doors == [101, 102], (line, doors))
    clear()
    line, doors = heights("level floor offset 0 0 -1")
    check("offset_outranks_level", "block at y=99" in line and doors == [100, 101], (line, doors))
    clear()
    reply = game.cmd("elevator install %d %d north %d %d size 99 3 3" % (x, z, low, high))
    check("bad_size_places_nothing", not reply.get("succeeded") and game.block_id(x, low, z) == "minecraft:air", reply_text(reply))
    reply = game.cmd("elevator install %d %d north %d %d level ceiling" % (x, z, low, high))
    check("bad_level_refused", not reply.get("succeeded") and game.block_id(x, low, z) == "minecraft:air", reply_text(reply))

    # A car standing at the lower stop, on a floor of iron.
    heights("doors none")
    game.fill("minecraft:iron_block", (x - 1, low - 1, z - 3), (x + 1, low - 1, z - 1))
    game.wait_ticks(30)
    at = lambda y: game.block_id(x, y - 1, z - 2) == "minecraft:iron_block"
    lower = "%d %d %d" % (x, low, z)
    upper = "%d %d %d" % (x, high, z)
    press = lambda y, hit: game.server.call("server_activate_block", x=x, y=y, z=z, face="north", hitY=hit, settleTicks=20)

    text = reply_text(game.cmd("elevator set %s controls hidden" % lower))
    hidden = [game.te(x, y, z).get("showButtons") for y in (low, high)]
    check("controls_hidden_on_every_floor", not any(hidden) and "2 controller" in text, (text, hidden))
    press(low, 0.9)
    check("hidden_button_does_nothing", at(low))
    check("info_reports_hidden", "hidden on 2 of 2" in reply_text(game.cmd("elevator info " + lower)))
    game.cmd("elevator set %s controls shown" % upper)
    check("controls_shown_again", all(game.te(x, y, z).get("showButtons") for y in (low, high)))
    press(low, 0.9)
    arrived, _ = game.poll(lambda: at(high), 20)
    check("shown_button_works", arrived)

    panel = (x + 5, low, z)
    where = "%d %d %d" % panel
    game.cmd("setblock %s minecraft:stone" % where)
    reply = game.cmd("elevator recall %s %s" % (lower, where))
    check("recall_refuses_what_is_not_a_panel", not reply.get("succeeded") and "minecraft:stone" in reply_text(reply), reply_text(reply))
    game.cmd("setblock %s csm:firealarmcontrolpanel" % where)
    text = reply_text(game.cmd("elevator recall %s %s" % (lower, where)))
    check("recall_pairs", ("returns to y=%d" % low) in text and where in text, text)
    check("info_reports_recall", ("returns to y=%d" % low) in reply_text(game.cmd("elevator info " + upper)))
    game.cmd("blockdata %s {a:1b}" % where)
    arrived, _ = game.poll(lambda: at(low), 30)
    check("recall_brings_the_car", arrived)
    check("info_reports_service", "fire_recall" in reply_text(game.cmd("elevator info " + lower)))
    # Unpaired while the alarm still sounds: released at once, and answers buttons again.
    game.cmd("elevator recall %s off" % lower)
    game.wait_ticks(5)
    text = reply_text(game.cmd("elevator info " + lower))
    check("recall_off_releases_the_car", "Service: normal" in text and "not paired" in text, text)
    press(low, 0.9)
    arrived, _ = game.poll(lambda: at(high), 20)
    check("released_car_answers", arrived)
    # An idle elevator's saved data is reused from one world save to the next, until it changes.
    game.poll(lambda: "Service: normal" in reply_text(game.cmd("elevator info " + lower)), 5)
    game.wait_ticks(260)  # past the wait at the floor, so that it is idle
    saved = Path(__file__).resolve().parents[2] / "run/server/world/data/capabilities.dat"
    names = []
    for name in ("SavedOne", "SavedTwo"):
        game.cmd("elevator set %s name %s" % (lower, name))
        for _ in range(2):  # the second save is the one that reuses
            game.wait_ticks(10)
            game.cmd("save-all")
        game.wait_ticks(20)
        data = gzip.decompress(saved.read_bytes())
        names.append((b"SavedOne" in data, b"SavedTwo" in data))
    check("changes_reach_the_save", names == [(True, False), (False, True)], names)
    check("recall_off_twice_refused", not game.cmd("elevator recall %s off" % lower).get("succeeded"))
    clear()
    return checks


def cabin_fast_render(game):
    """A door and a remote panel riding in a cabin are drawn where the cabin is, not a fraction of a
    block off. Both use fast renderers, which the game collects into a batch drawn after the cabin's own
    translation is gone. Three shots of a slow car; a gap between them and the floor is the fault."""
    x, z, low, high = -300, 300, 100, 125
    box = ((-308, low - 3, 288), (-292, high + 6, 304))
    game.teleport(x + 0.5, low + 14, z - 10.5, fly=True)
    game.wait_rendered(x, z, radius=32)
    game.fill("minecraft:air", *box)
    game.cmd("elevator install %d %d north %d %d size 3 3 3 doors none" % (x, z, low, high))
    game.cmd("elevator set %d %d %d speed 0.1" % (x, low, z))
    game.fill("minecraft:iron_block", (x - 1, low - 1, z - 3), (x + 1, low - 1, z - 1))
    game.cmd("elevator door %d %d %d single north" % (x - 1, low, z - 3))
    game.cmd("elevator panel button %d %d %d north with %d %d %d" % (x + 1, low, z - 3, x, low, z))
    game.wait_ticks(40)
    game.server.call("server_activate_block", x=x, y=low, z=z, face="north", hitY=0.9, settleTicks=30)
    departed = game.block_id(x, low - 1, z - 2) == "minecraft:air"
    for i in range(3):
        game.screenshot("cabin_fast_%d" % i, (x + 0.5, low + 7, z - 9), (x + 0.5, low + 7, z), fov=70, settle_ms=0)
    game.poll(lambda: game.block_id(x, high - 1, z - 2) == "minecraft:iron_block", 40)
    game.fill("minecraft:air", *box)
    return [Check("cabin_fast_render.departed", departed)]


def city(game, doors="double", key="city"):
    """A district of idle elevators -- 100 shafts of four floors with double doorways, every chunk
    loaded and a player in the middle -- for what elevators cost the server when nothing happens."""
    x0, z0, floors = -460, 340, (120, 124, 128, 132)
    box = ((x0 - 4, floors[0] - 2, z0 - 8), (x0 + 60, floors[-1] + 6, z0 + 62))
    game.server.call("server_keep_loaded", x=box[0][0], z=box[0][2], toX=box[1][0], toZ=box[1][2], idleSeconds=900)
    # The player first, so the district is loaded and its block entities tick. A server_keep_loaded
    # hold taken from here left the chunks unloaded by the time the installs ran.
    game.teleport(x0 + 30.5, floors[-1] + 10, z0 + 30.5, yaw=0, pitch=60, fly=True)
    game.wait_rendered(x0 + 30, z0 + 30, radius=48)
    game.fill("minecraft:air", *box)
    built = 0
    for i in range(10):
        for j in range(10):
            reply = game.cmd("elevator install %d %d north %s size 3 3 3 doors %s" % (x0 + 6 * i, z0 + 6 * j, " ".join(map(str, floors)), doors))
            built += bool(reply.get("succeeded"))
    if built != 100:
        return [Check(key + ".built", False, "%d of 100 elevators installed" % built)]
    game.wait_ticks(400)
    m = game.metrics
    median = lambda xs: sorted(xs)[len(xs) // 2]
    tick, door, controller = [], [], []
    for _ in range(3):
        ticking = game.server.call("server_profile_ticking", duration_seconds=8, top=5)
        rows = {t["block"]: t["totalMicros"] for t in table(ticking["tileEntities"]["byType"])}
        door.append(rows.get("movingelevators:elevator_door_block", 0))
        controller.append(rows.get("movingelevators:elevator_block", 0))
        tick.append(game.server.call("server_tick_stats")["last5s"]["meanMs"])
    m[key + ".server.tick_mean_ms"] = median(tick)
    m[key + ".server.door_micros_per_tick"] = median(door)
    m[key + ".server.controller_micros_per_tick"] = median(controller)
    # The client, looking down over the district from above its middle.
    import re
    work, be = [], []
    for _ in range(3):
        work.append(game.client.call("client_frame_stats", sample_seconds=6)["sampled"]["renderWork"]["meanMs"])
        text = game.client.call("client_profile_sections", duration_seconds=6, min_percent=0.1, max_depth=5)
        text = text if isinstance(text, str) else str(text)
        found = re.search(r"^\s*blockentities [0-9.]+% ([0-9.]+)ms", text, re.M)
        be.append(float(found.group(1)) if found else 0.0)
    m[key + ".client.renderWork_mean_ms"] = median(work)
    m[key + ".client.blockentities_ms"] = median(be)
    sections = game.server.call("server_profile_sections", duration_seconds=8)
    m[key + ".server.sections"] = sections if isinstance(sections, str) else str(sections)
    # Where the rest of the tick goes, by package: with nothing moving, the mod should barely appear.
    sample = game.server.call("game_cpu_sample", duration_seconds=10, interval_ms=1, top=25)
    m[key + ".server.cpu_sample"] = sample if isinstance(sample, str) else str(sample)
    game.fill("minecraft:air", *box)
    return []


def city_no_doors(game):
    """The same district without doorways, to split the client's block-entity time between the
    controllers' button faces and the doors."""
    return city(game, doors="none", key="city_no_doors")


def sample_mod(game, key, seconds=20):
    """What this mod costs the server thread, in microseconds a tick, from a CPU sample's whole call
    tree: under the world-tick handler that updates every elevator, and anywhere at all. A sampler
    sees time rather than calls, so it also catches what the block-entity profiler does not time."""
    import json
    reply = game.server.call("game_cpu_sample", duration_seconds=seconds, interval_ms=1, top=25)
    if isinstance(reply, str):
        reply = json.JSONDecoder().raw_decode(reply)[0]
    tree = json.loads(open(reply["file"], encoding="utf-8").read())
    total = tree["tree"]["samples"]

    def under(node, wanted):
        """Samples at or below the topmost frames that match, so nested matches count once."""
        if wanted(node["frame"]):
            return node["samples"]
        return sum(under(child, wanted) for child in node.get("children", []))

    # Busy samples are this share of the time; a tick is 50 ms of it.
    micros = (100 - reply["idlePercent"]) / 100 * 50000 / max(1, total)
    m = game.metrics
    m[key + ".server.elevator_micros_per_tick"] = round(micros * under(
        tree["tree"], lambda f: "ElevatorGroupCapability" in f and "onTick" in f), 1)
    m[key + ".server.mod_micros_per_tick"] = round(micros * under(
        tree["tree"], lambda f: "com.supermartijn642.movingelevators" in f), 1)
    m[key + ".server.busy_samples"] = total
    m[key + ".server.cpu_sample_file"] = reply["file"]


def district(game, x0, z0, count, pitch, floors, options):
    """Installs count elevators, ten to a row, each with a cabin standing at its lowest floor: a
    floor, two side walls and nobody aboard. Returns their columns, or None if any install failed."""
    columns = [(x0 + pitch * (i % 10), z0 + pitch * (i // 10)) for i in range(count)]
    for x, z in columns:
        reply = game.cmd("elevator install %d %d north %s size 3 3 3 %s" % (x, z, " ".join(map(str, floors)), options))
        if not reply.get("succeeded"):
            return None
    y = floors[0]
    game.place([{"x": x + dx, "y": y - 1, "z": z - dz, "block": "minecraft:iron_block"}
                for x, z in columns for dx in (-1, 0, 1) for dz in (1, 2, 3)]
               + [{"x": x + dx, "y": y + dy, "z": z - dz, "block": "minecraft:stonebrick"}
                  for x, z in columns for dx in (-1, 1) for dy in (0, 1) for dz in (1, 2, 3)])
    return columns


def city_cabins(game):
    """The idle district again, but with a cabin in every shaft, none of which has ever moved. That is
    a scripted build the day it is finished, and the one state in which an elevator has to look for
    its own cabin."""
    x0, z0, floors = -460, 340, (120, 124, 128, 132)
    box = ((x0 - 4, floors[0] - 2, z0 - 8), (x0 + 60, floors[-1] + 6, z0 + 62))
    game.teleport(x0 + 30.5, floors[-1] + 10, z0 + 30.5, yaw=0, pitch=60, fly=True)
    game.wait_rendered(x0 + 30, z0 + 30, radius=48)
    game.fill("minecraft:air", *box)
    if district(game, x0, z0, 100, 6, floors, "doors double") is None:
        return [Check("city_cabins.built", False)]
    game.wait_ticks(200)
    m = game.metrics
    ticks = []
    for _ in range(3):
        time.sleep(5)
        ticks.append(game.server.call("server_tick_stats")["last5s"]["meanMs"])
    m["city_cabins.server.tick_mean_ms"] = sorted(ticks)[1]
    sample_mod(game, "city_cabins")
    game.fill("minecraft:air", *box)
    return []


def city_moving(game):
    """Forty cars climbing a hundred blocks at once, each with an armour stand aboard: what elevators
    cost the server while they move. At the lowest speed one trip outlasts the measurement."""
    x0, z0, low, high = -460, 340, 120, 220
    box = ((x0 - 4, low - 2, z0 - 8), (x0 + 60, high + 6, z0 + 32))
    game.teleport(x0 + 30.5, high + 10, z0 + 12.5, yaw=0, pitch=60, fly=True)
    game.wait_rendered(x0 + 30, z0 + 12, radius=48)
    game.fill("minecraft:air", *box)
    columns = district(game, x0, z0, 40, 6, (low, high), "doors none")
    if columns is None:
        return [Check("city_moving.built", False)]
    for x, z in columns:
        game.cmd("elevator set %d %d %d speed 0.1" % (x, low, z))
        game.cmd("summon minecraft:armor_stand %.1f %d %.1f {Tags:[\"me_rider\"]}" % (x + 0.5, low, z - 1.5))
    # Power reaches a controller through the block behind it, all of them in the same tick.
    game.place([{"x": x, "y": high, "z": z + 1, "block": "minecraft:redstone_block"} for x, z in columns])
    game.wait_ticks(60)
    moving = lambda: sum(game.block_id(x, low - 1, z - 2) == "minecraft:air" for x, z in columns)
    checks = [Check("city_moving.all_departed", moving() == len(columns), "%d of %d" % (moving(), len(columns)))]
    m = game.metrics
    ticks = []
    for _ in range(2):
        time.sleep(5)
        ticks.append(game.server.call("server_tick_stats")["last5s"]["meanMs"])
    m["city_moving.server.tick_mean_ms"] = round(sum(ticks) / 2, 3)
    sample_mod(game, "city_moving", 15)
    arrived, _ = game.poll(lambda: all(game.block_id(x, high - 1, z - 2) == "minecraft:iron_block" for x, z in columns), 60, 2)
    checks.append(Check("city_moving.all_arrived", arrived is True))
    riders = game.cmd("execute @e[tag=me_rider,x=%d,y=%d,z=%d,dx=70,dy=6,dz=40] ~ ~ ~ testfor @s" % (x0 - 4, high - 1, z0 - 8))
    up = len([l for l in riders.get("output", []) if "Found" in l])
    checks.append(Check("city_moving.riders_carried", up == len(columns), "%d of %d; %s" % (up, len(columns), str(riders)[:120])))
    game.cmd("kill @e[tag=me_rider]")
    game.fill("minecraft:air", *box)
    return checks


ORDER = [adoption, idle, hall_call_and_doors, obstruction, redstone, rides, fire_recall_blocked,
         screenshots, moving_cabin_render, performance, panel_performance, close_stops, settled_doors, commands, cabin_fast_render,
         city, city_no_doors, city_cabins, city_moving]
