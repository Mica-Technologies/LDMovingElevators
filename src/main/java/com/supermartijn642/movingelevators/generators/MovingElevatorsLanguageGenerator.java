package com.supermartijn642.movingelevators.generators;

import com.supermartijn642.core.generator.LanguageGenerator;
import com.supermartijn642.core.generator.ResourceCache;
import com.supermartijn642.movingelevators.MovingElevators;

/**
 * Created 14/02/2022 by SuperMartijn642
 */
public class MovingElevatorsLanguageGenerator extends LanguageGenerator {

    public MovingElevatorsLanguageGenerator(ResourceCache cache){
        super("movingelevators", cache, "en_us");
    }

    @Override
    public void generate(){
        // Moving Elevators' item group
        this.itemGroup(MovingElevators.GROUP, "Moving Elevators");

        // Elevator controller
        this.block(MovingElevators.elevator_block, "Elevator Controller");
        this.translation("movingelevators.elevator_controller.tooltip", "Place elevator controllers above each other to create floors for an elevator");

        // Elevator display
        this.block(MovingElevators.display_block, "Elevator Display");
        this.translation("movingelevators.elevator_display.tooltip", "Shows an elevators' floors when placed on top of an elevator controller or remote elevator panel");

        // Remote elevator panel
        this.block(MovingElevators.button_block, "Remote Elevator Panel");
        this.translation("movingelevators.remote_controller.tooltip", "Can be bound to an elevator controller by right-clicking on it");
        this.translation("movingelevators.remote_controller.tooltip.bound", "Bound to elevator controller at (%1$d, %2$d, %3$d) in %4$s");
        this.translation("movingelevators.remote_controller.bind", "Bound to Elevator Controller!");
        this.translation("movingelevators.remote_controller.not_bound", "The block must be bound to an Elevator Controller!");
        this.translation("movingelevators.remote_controller.wrong_dimension", "The block must be in the same dimension as the Elevator Controller!");
        this.translation("movingelevators.remote_controller.controller_location", "Bound to elevator controller at (%1$d, %2$d, %3$d)");
        this.translation("movingelevators.remote_controller.clear", "Cleared stored elevator location!");

        // Remote elevator display
        this.block(MovingElevators.remote_display_block, "Remote Elevator Display");
        this.translation("movingelevators.remote_display.tooltip", "Shows the floor an elevator is currently at. Bind it to an elevator controller by right-clicking on it");

        // Remote elevator indicator
        this.block(MovingElevators.remote_indicator_block, "Remote Elevator Indicator");
        this.translation("movingelevators.remote_indicator.tooltip", "A slim wall-mounted panel showing the floor an elevator is currently at. Bind it to an elevator controller by right-clicking on it");

        // Elevator bank indicator
        this.block(MovingElevators.bank_indicator_block, "Elevator Bank Indicator");
        this.translation("movingelevators.bank_indicator.tooltip", "One wall-mounted readout for a whole bank: a column per elevator, each showing that elevator's name, the floor its cabin is at and which way it is going, so a landing needs one plate rather than one per shaft. Link it to ONE elevator controller in each shaft it should show \u2014 right-click that controller with it \u2014 exactly like the bank lobby panel. The plate widens itself to fit however many you link. Right-click the placed block to see what it is linked to");
        // Same shape as the lobby panel's header -- fixture, dash, what it speaks for -- but naming no
        // landing, because this fixture has none: it reports on the bank wherever it happens to hang.
        // It is called through the same shared reporter, which passes a landing argument regardless, so
        // this deliberately has no placeholder to spend it on. A "%s" here would print the word "null",
        // whereas an argument a translation does not use is simply dropped.
        this.translation("movingelevators.bank_indicator.status.header", "Bank indicator \u2014 linked elevators");
        this.translation("movingelevators.bank_indicator.status.overflow", "  %s more are linked but not shown: the plate widens to %s elevators and no further.");

        // Remote elevator call panel
        this.block(MovingElevators.remote_call_panel_block, "Remote Elevator Call Panel");
        this.translation("movingelevators.remote_call_panel.tooltip", "A wall-mounted landing panel with a floor readout and up/down call buttons. Bind it to an elevator controller by right-clicking on it. Right-click a controller in each of several shafts to have one panel serve them all \u2014 a press then sends whichever of them is best placed to answer. Right-click a controller again to unlink it; sneak and right-click the air to empty the item. Sneak-click a placed panel to see what it is linked to");
        this.translation("movingelevators.remote_call_panel.status.header", "Call panel \u2014 landing %s");

        // Elevator car panel
        this.block(MovingElevators.elevator_car_panel_block, "Elevator Car Panel");
        this.translation("movingelevators.elevator_car_panel.tooltip", "The panel you ride with: shows the current floor and direction, and opens a floor list when clicked. Bind it to an elevator controller by right-clicking on it");
        this.translation("movingelevators.floor_select.title", "Select a floor");
        this.translation("movingelevators.floor_select.current", "Currently at %s");

        // Bank car panel
        this.block(MovingElevators.bank_car_panel_block, "Elevator Bank Car Panel");
        this.translation("movingelevators.bank_car_panel.tooltip", "The panel you ride with in an elevator bank: shows the current floor and direction, and opens the doors or rings the alarm when clicked. It has no floor buttons, because in a bank you enter your destination at the lobby panel before you board. Bind it to an elevator controller by right-clicking on it");
        // Titles for the controls the bank car panel does offer. Two keys rather than one with an
        // optional argument, because an unnamed elevator should not leave a gap in the title.
        this.translation("movingelevators.car_controls.title", "Elevator");
        this.translation("movingelevators.car_controls.title_named", "Elevator %s");

        // Bank lobby panel
        this.block(MovingElevators.bank_lobby_panel_block, "Elevator Bank Lobby Panel");
        this.translation("movingelevators.bank_lobby_panel.tooltip", "Link it to ONE elevator controller in each shaft it should serve \u2014 right-click that controller with it. The panel finds the rest of the shaft's floors, and its own landing, by itself, so there is no need to link every floor. Right-click a controller again to unlink it. The item keeps its links after you place a panel, so one lobby panel per floor takes no extra work; sneak and right-click the air to empty it for a different bank. Sneak-click a placed panel to see what it is linked to");
        this.translation("movingelevators.bank_lobby.title", "Enter your destination floor");
        this.translation("movingelevators.bank_lobby.unbound", "This panel isn't linked to any elevators yet");
        this.translation("movingelevators.bank_lobby.no_car", "No linked elevator can reach that floor");
        this.translation("movingelevators.bank_lobby.dispatched", "An elevator is on its way \u2014 going to %s");
        this.translation("movingelevators.bank_lobby.dispatched_named", "Elevator %s is on its way \u2014 going to %s");
        this.translation("movingelevators.bank_lobby.ready", "An elevator is ready to board \u2014 going to %s");
        this.translation("movingelevators.bank_lobby.ready_named", "Elevator %s is ready to board \u2014 going to %s");
        this.translation("movingelevators.bank_lobby.floors_more", "%s, %s");
        this.translation("movingelevators.bank_lobby.floors_last", "%s and %s");
        this.translation("movingelevators.elevator_screen.elevator_name", "Elevator name");

        this.translation("movingelevators.bank_lobby_panel.status.header", "Bank lobby panel \u2014 landing %s");
        this.translation("movingelevators.bank_lobby_panel.status.none", "  Not linked to any elevator. Right-click one controller in each shaft with a panel item, then place the panel.");
        this.translation("movingelevators.bank_lobby_panel.status.elevator", "  Elevator %s: shaft at %s, serving %s floors");
        this.translation("movingelevators.bank_lobby_panel.status.missing", "  Elevator %s: the controller at %s is gone");
        this.translation("movingelevators.bank_lobby_panel.status.aligned", "  Linked elevators agree on every floor they share.");
        this.translation("movingelevators.bank_lobby_panel.status.mismatch", "  These elevators disagree about a shared floor's name or height. Shafts may serve different floors, but the ones they share must line up.");
        this.translation("movingelevators.bank_lobby_panel.misaligned", "Not linked: that elevator disagrees with one already linked about a floor \u2014 %s. Shafts in a bank may serve different floors, but a floor they share must have the same name and the same height.");
        this.translation("movingelevators.bank_lobby_panel.bound", "Elevator linked. This panel now serves %s elevator(s)");
        this.translation("movingelevators.bank_lobby_panel.unbound_one", "Elevator unlinked. This panel now serves %s elevator(s)");
        this.translation("movingelevators.bank_lobby_panel.copied", "Copied. This panel item now serves %s elevator(s)");

        // Elevator doors
        this.block(MovingElevators.elevator_door_block, "Elevator Door");
        this.translation("movingelevators.elevator_door.tooltip", "A 2x2 sliding doorway. Place it at an elevator landing and it finds that elevator by itself: it opens when the cabin arrives and closes again on its own. Redstone power forces it open");
        this.block(MovingElevators.elevator_single_door_block, "Elevator Door (Narrow)");
        this.translation("movingelevators.elevator_single_door.tooltip", "A 1x2 sliding doorway. Place it at an elevator landing and it finds that elevator by itself: it opens when the cabin arrives and closes again on its own. Redstone power forces it open");
        this.translation("movingelevators.elevator_door.status.header", "Elevator door status:");
        this.translation("movingelevators.elevator_door.status.searching", "  No elevator landing found within %s blocks at this height.");
        this.translation("movingelevators.elevator_door.status.bound", "  Bound to controller at (%1$s, %2$s, %3$s)");
        this.translation("movingelevators.elevator_door.status.no_group", "  That controller is gone, or belongs to a different elevator.");
        this.translation("movingelevators.elevator_door.status.landing", "  Door at y=%1$s serves landing y=%2$s");
        this.translation("movingelevators.elevator_door.status.cabin", "  Cabin at this landing: %1$s (cabin is on floor index %2$s)");
        this.translation("movingelevators.elevator_door.status.half", "  Upper half: %1$s, open ticks left: %2$s");
        this.translation("movingelevators.elevator_door.status.requests", "  Open now: %1$s (unseen open request: %2$s, close: %3$s)");
        this.translation("movingelevators.elevator_door.not_bound", "These doors are not bound to an elevator controller!");
        this.translation("movingelevators.elevator_door.no_room", "Not enough room for the doorway.");

        // The /elevator command. Read by players' clients as usual, and by the command itself on the
        // server for senders that cannot translate -- see commands/Replies.
        String command = "commands.movingelevators.elevator.";
        this.translation(command + "usage", "/elevator install <x> <z> <facing> <y>[:<name>]... [size <w> <d> <h>] [offset <s> <d> <h>] [level stand|floor] [name <text>] [doors double|single|none] [callpanels] [replace] | floors <x> <z> <facing> <y>[:<name>]... [replace] | cabin <controller x y z> [size <w> <d> <h>] [offset <s> <d> <h>] | set <controller x y z> name [text]|speed <n>|sound <scheme>|music on|off|controls shown|hidden | floor <controller x y z> name [text]|color <dye> | doors <controller x y z> [double|single] [replace] | door <x y z> [double|single] [<facing>] [replace] | panel <type> <x y z> [<facing>] [with <controller x y z>]... [replace] | recall <controller x y z> <panel x y z>|off | info <controller x y z>. In install, <y> is the controller's height, level with the feet of people in the cabin; the cabin's floor is the block below, or at <y> itself with 'level floor'");
        this.translation(command + "unknown_option", "Unknown option '%s'. See /help elevator");
        this.translation(command + "not_a_direction", "'%s' is not a direction: expected north, south, east or west");
        this.translation(command + "not_controller", "There is no elevator controller at %s");
        this.translation(command + "no_group", "The controller at %s could not join an elevator");
        this.translation(command + "blocked", "Nothing was placed: %2$s is in the way at %1$s. Clear it, or add 'replace'");
        this.translation(command + "unloaded", "Nothing was placed: %s is not loaded");
        this.translation(command + "name_too_long", "'%1$s' is too long: names are at most %2$s characters, as in the elevator's screen");
        // door, doors
        this.translation(command + "door.placed", "Placed a %1$s doorway at %2$s facing %3$s, bound to elevator %4$s, landing y=%5$s");
        this.translation(command + "door.placed_unbound", "Placed a %1$s doorway at %2$s facing %3$s. No elevator landing is within %4$s blocks at this height yet; the door binds itself once one is built");
        this.translation(command + "door.no_facing", "Cannot tell which way this doorway should face: no cabin stands directly beside it within %s blocks at this height. Give north, south, east or west");
        this.translation(command + "doors.facing_given", "'doors' always faces each doorway out of the cabin's front, so it takes no direction");
        this.translation(command + "doors.too_narrow", "The cabin is %s block(s) wide, too narrow for a double doorway. Use 'single'");
        this.translation(command + "doors.header", "Elevator %1$s, doorways facing %2$s, %3$s landing(s):");
        this.translation(command + "doors.landing_placed", "  Landing y=%1$s: placed at %2$s");
        this.translation(command + "doors.landing_exists", "  Landing y=%1$s: already has a doorway at %2$s");
        this.translation(command + "doors.landing_blocked", "  Landing y=%1$s: %2$s is in the way at %3$s");
        this.translation(command + "doors.landing_unloaded", "  Landing y=%1$s: %2$s is not loaded");
        this.translation(command + "doors.summary", "Placed %1$s of %2$s %3$s doorway(s)");
        // floors
        this.translation(command + "floors.header", "Elevator controllers at x=%1$s z=%2$s facing %3$s, %4$s floor(s):");
        this.translation(command + "floors.placed", "  Floor %s: placed");
        this.translation(command + "floors.exists", "  Floor %s: already has this elevator's controller");
        this.translation(command + "floors.other_facing", "  Floor y=%1$s: a controller facing %2$s is already there, which belongs to a different elevator");
        this.translation(command + "floors.blocked", "  Floor y=%1$s: %2$s is in the way");
        this.translation(command + "floors.unloaded", "  Floor y=%s: not loaded");
        this.translation(command + "floors.summary", "Placed %1$s of %2$s controller(s)");
        this.translation(command + "floors.bad_height", "y=%s is outside the world");
        this.translation(command + "floors.cabin_taller_than_gap", "The cabin is %1$s tall, but two stops are only %2$s apart: standing at one, it fills the other's cabin space too, so the car cannot move. Shape it with 'cabin <controller> size <width> <depth> %2$s' or less");
        // cabin
        this.translation(command + "cabin.moving", "The car is moving; its cabin can only be reshaped while it stands at a landing");
        this.translation(command + "cabin.out_of_range", "A %1$s of %2$s is out of range: it can be %3$s to %4$s. Nothing was changed");
        this.translation(command + "cabin.taller_than_gap", "A cabin %1$s tall does not fit between the stops at y=%2$s and y=%3$s, which are %4$s apart: standing at one, it would fill the other's cabin space too, and the car could never tell which landing it is at. Make it %4$s tall or less. Nothing was changed");
        this.translation(command + "cabin.report", "Cabin: %1$s wide, %2$s deep, %3$s tall; side offset %4$s, depth offset %5$s, height offset %6$s");
        this.translation(command + "cabin.footprint", "  At the lowest landing (y=%6$s) it covers x %1$s to %3$s, z %2$s to %4$s, with its floor on y=%5$s");
        this.translation(command + "cabin.stop", "  Stop %1$s: cabin floor block at y=%2$s, players stand at y=%3$s, doorway y=%3$s to %4$s");
        this.translation(command + "cabin.limits", "  Limits: width and depth 1 to %1$s, height 1 to %2$s, side offset %3$s to %4$s, depth offset 0 to %5$s, height offset %6$s to %7$s");
        // set
        this.translation(command + "set.unknown_setting", "Unknown setting '%s': expected name, speed, sound, music or controls");
        this.translation(command + "set.name", "Elevator renamed: now %s");
        this.translation(command + "set.name_cleared", "Elevator %s no longer has a name");
        this.translation(command + "set.speed", "Elevator %1$s now travels at %2$s blocks per tick");
        this.translation(command + "set.sound", "Elevator %1$s sounds: %2$s");
        this.translation(command + "set.unknown_sound", "Unknown sound scheme '%1$s': expected %2$s");
        this.translation(command + "set.music", "Elevator %1$s cabin music: %2$s");
        this.translation(command + "set.controls", "Elevator %1$s: buttons now %2$s on its %3$s controller(s)");
        // recall
        this.translation(command + "recall.paired", "Elevator %1$s returns to %2$s when the fire alarm panel at %3$s sounds");
        this.translation(command + "recall.off", "Elevator %s is no longer paired to a fire alarm panel");
        this.translation(command + "recall.not_paired", "Elevator %s is not paired to a fire alarm panel");
        this.translation(command + "recall.no_csm", "Fire recall needs City Super Mod's fire alarms, which are not installed");
        this.translation(command + "recall.unloaded", "Nothing was paired: %s is not loaded");
        this.translation(command + "recall.not_a_panel", "Nothing was paired: the block at %1$s is %2$s, not a fire alarm panel");
        // floor
        this.translation(command + "floor.unknown_setting", "Unknown floor setting '%s': expected name or color");
        this.translation(command + "floor.name", "Elevator %1$s, floor now %2$s");
        this.translation(command + "floor.color", "Elevator %1$s, floor %2$s now labelled in %3$s");
        this.translation(command + "floor.unknown_color", "Unknown color '%1$s': expected one of %2$s");
        // panel
        this.translation(command + "panel.unknown_type", "Unknown panel type '%1$s': expected one of %2$s");
        this.translation(command + "panel.placed", "Placed %1$s at %2$s facing %3$s, serving %4$s");
        this.translation(command + "panel.rebound", "Rebound %1$s at %2$s, facing %3$s, to serve %4$s");
        this.translation(command + "panel.no_landing", "No elevator has a landing within %1$s blocks of here at y=%2$s. Add 'with <controller x y z>'");
        this.translation(command + "panel.no_bank", "No elevator has a landing within %1$s blocks of here at y=%2$s. Add 'with <controller x y z>' for each elevator of the bank");
        this.translation(command + "panel.one_elevator", "A %s serves one elevator: give 'with' once");
        this.translation(command + "panel.not_at_landing", "Elevator %1$s has no landing at y=%2$s, so a panel here would have no floor to serve");
        this.translation(command + "panel.misaligned", "Elevator %1$s cannot share a bank with the others: %2$s");
        this.translation(command + "panel.no_facing", "Cannot tell which way this should face. Give north, south, east or west");
        this.translation(command + "panel.no_wall", "Nothing to hang it on: a panel facing %2$s needs a solid block at %1$s");
        this.translation(command + "panel.no_walls", "Nothing to hang it on: no solid block stands beside %s");
        this.translation(command + "panel.several_walls", "There are walls on several sides of %1$s. Give the way the panel should face: %2$s");
        // info
        this.translation(command + "info.header", "Elevator %1$s, %2$s floor(s):");
        this.translation(command + "info.floor", "  Floor %1$s: %2$s doorway(s), %3$s call panel(s), %4$s other fixture(s)");
        this.translation(command + "info.stray", "  Not at any landing: %1$s doorway(s), %2$s other fixture(s)");
        this.translation(command + "info.bank", "  Bank fixtures listing this elevator: %1$s lobby panel(s), %2$s bank indicator(s)");
        this.translation(command + "info.car_parked", "  Car: standing at %s");
        this.translation(command + "info.car_nowhere", "  Car: not standing at any landing");
        this.translation(command + "info.car_moving", "  Car: moving %2$s, at y=%1$s");
        this.translation(command + "info.settings", "  Speed %1$s blocks per tick, sounds %2$s, cabin music %3$s");
        this.translation(command + "info.controls", "  Controller buttons: hidden on %1$s of %2$s");
        this.translation(command + "info.recall", "  Fire recall: returns to %1$s when the panel at %2$s sounds");
        this.translation(command + "info.recall_none", "  Fire recall: not paired to a panel");
        this.translation(command + "info.service", "  Service: %1$s%2$s");
        this.translation(command + "info.loaded_only", "  Fixtures are counted in loaded chunks only");
        // install
        this.translation(command + "install.callpanels_without_doors", "'callpanels' hangs each call panel beside a doorway, so it needs doors");
        this.translation(command + "install.no_elevator", "No controllers could be placed, so there is no elevator to finish");
        this.translation(command + "install.no_call_panel", "  Floor %s: no call panel, as there is no wall beside the doorway to hang one on");
        this.translation(command + "install.done", "Installed elevator %s");
        this.translation("movingelevators.floor_select.door_open", "Open doors");
        this.translation("movingelevators.floor_select.door_close", "Close doors");

        // Floor name
        this.translation("movingelevators.floor_name", "Floor %d");

        // Elevator screen
        this.translation("movingelevators.elevator_screen.cabin_width", "Cabin width");
        this.translation("movingelevators.elevator_screen.cabin_depth", "Cabin depth");
        this.translation("movingelevators.elevator_screen.cabin_height", "Cabin height");
        this.translation("movingelevators.elevator_screen.cabin_width.increase_size", "Increase width");
        this.translation("movingelevators.elevator_screen.cabin_depth.increase_size", "Increase depth");
        this.translation("movingelevators.elevator_screen.cabin_height.increase_size", "Increase height");
        this.translation("movingelevators.elevator_screen.cabin_width.decrease_size", "Decrease width");
        this.translation("movingelevators.elevator_screen.cabin_depth.decrease_size", "Decrease depth");
        this.translation("movingelevators.elevator_screen.cabin_height.decrease_size", "Decrease height");
        this.translation("movingelevators.elevator_screen.cabin_width.increase_offset", "Move right");
        this.translation("movingelevators.elevator_screen.cabin_depth.increase_offset", "Move forward");
        this.translation("movingelevators.elevator_screen.cabin_height.increase_offset", "Move up");
        this.translation("movingelevators.elevator_screen.cabin_width.decrease_offset", "Move left");
        this.translation("movingelevators.elevator_screen.cabin_depth.decrease_offset", "Move backward");
        this.translation("movingelevators.elevator_screen.cabin_height.decrease_offset", "Move down");
        this.translation("movingelevators.elevator_screen.current_floor", "Floor");
        this.translation("movingelevators.elevator_screen.elevator", "Elevator");
        this.translation("movingelevators.elevator_screen.floor_name", "Floor name");
        this.translation("movingelevators.elevator_screen.cabin_size", "Cabin size");
        this.translation("movingelevators.elevator_screen.elevator_speed", "Speed");
        this.translation("movingelevators.elevator_screen.current_speed", "%s blocks/tick");
        this.translation("movingelevators.elevator_screen.sounds", "Sounds: %s");
        this.translation("movingelevators.elevator_screen.sounds.off", "Off");
        this.translation("movingelevators.elevator_screen.hide_controls", "Hide controls: %s");
        this.translation("movingelevators.elevator_screen.hide_controls.on", "True");
        this.translation("movingelevators.elevator_screen.hide_controls.off", "False");

        // Elevator arrive sound
        this.translation("movingelevators.elevator.arrive_sound", "Elevator stops");
        this.translation("movingelevators.elevator.passing_floor_sound", "Elevator passes a floor");
        this.translation("movingelevators.elevator.arrive_ding_sound", "Elevator chimes");
        this.translation("movingelevators.elevator.door_open_sound", "Elevator doors open");
        this.translation("movingelevators.elevator.door_close_sound", "Elevator doors close");

        this.translation("movingelevators.elevator_screen.sound_scheme", "Sound scheme");
        this.translation("movingelevators.sound_scheme.standard", "Standard");
        this.translation("movingelevators.sound_scheme.modern", "Modern");

        this.translation("movingelevators.elevator_screen.out_of_service", "Out of service: %s");
        this.translation("movingelevators.elevator_screen.out_of_service.yes", "True");
        this.translation("movingelevators.elevator_screen.out_of_service.no", "False");
        this.translation("movingelevators.service_mode.normal", "Normal service");
        this.translation("movingelevators.service_mode.independent", "Independent service");
        this.translation("movingelevators.service_mode.out_of_service", "Out of service");
        this.translation("movingelevators.service_mode.not_allowed", "Looks like this requires a key I don't have...");
        this.translation("movingelevators.floor_select.independent", "Independent service: %s");
        this.translation("movingelevators.floor_select.independent.what", "Answers its own buttons only, not the floors");
        this.translation("movingelevators.floor_select.independent.key", "Turning it requires permission");
        // Two letters, because it shares a readout built for floor numbers.
        this.translation("movingelevators.independent_service.short", "IS");
        this.translation("movingelevators.out_of_service.marquee", "OUT OF SERVICE");
        this.translation("movingelevators.fire_recall.marquee", "FIRE RECALL");
        this.item(MovingElevators.alarm_linker, "Elevator Alarm Linker");
        this.translation("movingelevators.alarm_linker.tooltip", "SNEAK and right-click a fire alarm panel, then right-click an elevator controller. The elevator returns to that controller's floor whenever that alarm sounds. City Super Mod's own fire alarm linker works for the second step too. Sneak and right-click the air to forget the panel");
        this.translation("movingelevators.alarm_linker.tooltip.holding", "Holding fire alarm panel at %s \u2014 now right-click an elevator controller");
        this.translation("movingelevators.alarm_linker.selected", "Fire alarm panel selected at %s \u2014 now right-click an elevator controller");
        this.translation("movingelevators.alarm_linker.no_panel", "Sneak and right-click a fire alarm panel first");
        this.translation("movingelevators.alarm_linker.no_elevator", "That controller is not part of an elevator yet");
        this.translation("movingelevators.alarm_linker.paired", "Elevator paired to the fire alarm panel at %s");
        this.translation("movingelevators.alarm_linker.cleared", "Forgot the fire alarm panel");
        this.translation("movingelevators.service_mode.fire_recall", "Fire recall");

        // Two halves of the flashing emergency readout, abbreviating "emergency stop". Separate keys
        // rather than one string because a translation may not split at the same point English does.
        this.translation("movingelevators.emergency.flash_first", "E");
        this.translation("movingelevators.emergency.flash_second", "ST");

        this.translation("movingelevators.elevator.alarm_sound", "Elevator alarm rings");
        this.translation("movingelevators.elevator.overload_sound", "Elevator overloaded");
        this.translation("movingelevators.elevator.depart_sound", "Elevator sets off");
        this.translation("movingelevators.elevator.call_accepted_sound", "Elevator button beeps");
        this.translation("movingelevators.elevator.cabin_music", "Elevator music plays");
        this.translation("movingelevators.floor_select.music", "Cabin music: %s");
        this.translation("movingelevators.floor_select.music.on", "On");
        this.translation("movingelevators.floor_select.music.off", "Off");
        // Scrolled two characters at a time across a floor readout, so a translation wants to be
        // short and to read in pairs.
        this.translation("movingelevators.overload.marquee", "OVERLOAD");
        this.translation("movingelevators.floor_select.emergency_stop", "Emergency stop");
        this.translation("movingelevators.floor_select.alarm", "Alarm");
        this.translation("movingelevators.floor_select.alarm.tooltip", "Hold to ring the alarm");

        // Elevator feedback
        this.translation("movingelevators.elevator.invalid_block", "Invalid block '%s' in cabin at %s.");
        this.translation("movingelevators.elevator.empty", "No cabin at the current floor.");
        this.translation("movingelevators.elevator.obstructed", "Cabin space is obstructed by block '%s' at %s.");
        this.translation("movingelevators.elevator.no_cabins", "There are no available cabins.");
        this.translation("movingelevators.elevator.cabin_taller_than_gap", "This cabin is %1$s tall but two of its stops are only %2$s apart, so it seems to stand at both and the car cannot move. Make the cabin %2$s tall or less.");
        this.translation("movingelevators.elevator.stray_cabin", "This shaft still looks like it holds a cabin at %s. A shaft holds one cabin, and a loose block left in the cabin space at a landing is carried as though it were the cab. Clear the shaft.");
        this.translation("movingelevators.elevator.stray_cabin.more", "%s and %s");
    }
}
