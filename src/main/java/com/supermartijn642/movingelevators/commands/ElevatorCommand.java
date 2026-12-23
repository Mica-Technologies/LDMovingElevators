package com.supermartijn642.movingelevators.commands;

import com.supermartijn642.movingelevators.elevator.ElevatorSoundScheme;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;
import java.util.stream.Collectors;

/**
 * {@code /elevator}: builds and configures elevators by command, for builds too large to do by hand
 * and for anything that builds without a player's hand at all.
 * <p>
 * Placing an elevator's parts from a tool rather than a hand -- {@code /setblock}, a structure paste,
 * an automated builder -- sets blocks with none of what placing them as items sets up: a doorway's
 * other cells and halves, a panel's binding, a controller's place in its elevator. These commands do
 * all of that, and read it back.
 * <p>
 * Created for the Mica Technologies fork.
 */
public class ElevatorCommand extends CommandBase {

    /** Subcommands, in the order they are offered: roughly the order an elevator is built in. */
    private static final List<String> SUBCOMMANDS = Arrays.asList(
        "install", "floors", "cabin", "set", "floor", "doors", "door", "panel", "recall", "info");

    @Override
    public String getName(){
        return "elevator";
    }

    @Override
    public List<String> getAliases(){
        return Collections.singletonList("movingelevators");
    }

    @Override
    public String getUsage(ICommandSender sender){
        return Replies.usage(sender);
    }

    @Override
    public int getRequiredPermissionLevel(){
        return 2;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException{
        if(args.length == 0)
            throw new WrongUsageException(this.getUsage(sender));
        World level = sender.getEntityWorld();
        Words words = new Words(sender, args, 1);
        switch(args[0].toLowerCase(Locale.ROOT)){
            case "install":
                InstallCommand.install(sender, level, words);
                break;
            case "floors":
                ShaftCommands.floors(sender, level, words);
                break;
            case "cabin":
                ShaftCommands.cabin(sender, level, words);
                break;
            case "set":
                ShaftCommands.set(sender, level, words);
                break;
            case "floor":
                ShaftCommands.floor(sender, level, words);
                break;
            case "doors":
                DoorCommands.doors(sender, level, words);
                break;
            case "door":
                DoorCommands.door(sender, level, words);
                break;
            case "panel":
                FixtureCommands.panel(sender, level, words);
                break;
            case "recall":
                ShaftCommands.recall(sender, level, words);
                break;
            case "info":
                ShaftCommands.info(sender, level, words);
                break;
            default:
                throw new WrongUsageException(this.getUsage(sender));
        }
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, @Nullable BlockPos targetPos){
        if(args.length == 1)
            return getListOfStringsMatchingLastWord(args, SUBCOMMANDS);
        String subcommand = args[0].toLowerCase(Locale.ROOT);
        int word = args.length - 1; // index of the word being completed
        switch(subcommand){
            case "install":
            case "floors":
                if(word <= 2)
                    return getTabCompletionCoordinateXZ(args, 1, targetPos);
                if(word == 3)
                    return getListOfStringsMatchingLastWord(args, "north", "south", "east", "west");
                return subcommand.equals("install")
                    ? getListOfStringsMatchingLastWord(args, "size", "offset", "level", "name", "doors", "callpanels", "replace", "double", "single", "none", "stand", "floor")
                    : getListOfStringsMatchingLastWord(args, "replace");
            case "panel":
                if(word == 1)
                    return getListOfStringsMatchingLastWord(args, Arrays.stream(FixtureCommands.Kind.values()).map(kind -> kind.word).collect(Collectors.toList()));
                if(word <= 4)
                    return getTabCompletionCoordinate(args, 2, targetPos);
                return getListOfStringsMatchingLastWord(args, "with", "north", "south", "east", "west", "replace");
            case "recall":
                if(word <= 3)
                    return getTabCompletionCoordinate(args, 1, targetPos);
                List<String> panel = new ArrayList<>(word <= 6 ? getTabCompletionCoordinate(args, 4, targetPos) : Collections.emptyList());
                if(word == 4)
                    panel.addAll(getListOfStringsMatchingLastWord(args, "off"));
                return panel;
            default:
                if(word <= 3)
                    return getTabCompletionCoordinate(args, 1, targetPos);
                return getListOfStringsMatchingLastWord(args, options(subcommand, args[4].toLowerCase(Locale.ROOT), word));
        }
    }

    /** What may follow a subcommand's position, for completion. */
    private static List<String> options(String subcommand, String setting, int word){
        switch(subcommand){
            case "cabin":
                return Arrays.asList("size", "offset");
            case "set":
                if(word == 4)
                    return Arrays.asList("name", "speed", "sound", "music", "controls");
                if(setting.equals("sound")){
                    List<String> sounds = new ArrayList<>(Collections.singletonList("off"));
                    for(ElevatorSoundScheme scheme : ElevatorSoundScheme.values())
                        sounds.add(scheme.name().toLowerCase(Locale.ROOT));
                    return sounds;
                }
                if(setting.equals("controls"))
                    return Arrays.asList("shown", "hidden");
                return setting.equals("music") ? Arrays.asList("on", "off") : Collections.emptyList();
            case "floor":
                if(word == 4)
                    return Arrays.asList("name", "color");
                return setting.equals("color")
                    ? Arrays.stream(EnumDyeColor.values()).map(EnumDyeColor::getName).collect(Collectors.toList()) : Collections.emptyList();
            case "doors":
                return Arrays.asList("double", "single", "replace");
            case "door":
                return Arrays.asList("double", "single", "north", "south", "east", "west", "replace");
            default:
                return Collections.emptyList();
        }
    }
}
