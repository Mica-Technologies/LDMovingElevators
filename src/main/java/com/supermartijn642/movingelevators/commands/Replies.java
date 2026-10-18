package com.supermartijn642.movingelevators.commands;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.IllegalFormatException;
import java.util.Map;

/**
 * How the {@code /elevator} commands talk back.
 * <p>
 * English for the senders that cannot translate: the server console, RCON, command blocks, and with
 * them every automated builder driving the server. A dedicated server only loads the old
 * {@code .lang} files, and this mod's are JSON, so a translatable message reaches the console as its
 * bare key. Players still get a translatable one, rendered in their own language.
 * <p>
 * Created for the Mica Technologies fork.
 */
final class Replies {

    static final String KEY = "commands.movingelevators.elevator.";

    private static Map<String,String> english;

    private Replies(){
    }

    static boolean translatesForItself(ICommandSender sender){
        return sender instanceof EntityPlayerMP;
    }

    /** Sends {@code KEY + key}, formatted with {@code args}. */
    static void message(ICommandSender sender, String key, Object... args){
        sender.sendMessage(translatesForItself(sender)
            ? new TextComponentTranslation(KEY + key, args) : new TextComponentString(english(KEY + key, args)));
    }

    /** A failure carrying {@code KEY + key}, for the command to throw. */
    static CommandException failure(ICommandSender sender, String key, Object... args){
        // CommandException translates its message; an English sentence is not a key, and comes
        // through unchanged so long as it carries no arguments of its own.
        return translatesForItself(sender) ? new CommandException(KEY + key, args) : new CommandException(english(KEY + key, args));
    }

    /** The usage line, in whichever form the sender can read. */
    static String usage(ICommandSender sender){
        return translatesForItself(sender) ? KEY + "usage" : english(KEY + "usage");
    }

    private static String english(String key, Object... args){
        if(english == null){
            Map<String,String> loaded = new HashMap<>();
            try(InputStream stream = Replies.class.getResourceAsStream("/assets/movingelevators/lang/en_us.json")){
                if(stream != null)
                    for(Map.Entry<String,JsonElement> entry : new JsonParser().parse(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject().entrySet())
                        loaded.put(entry.getKey(), entry.getValue().getAsString());
            }catch(IOException | RuntimeException ignored){
                // Falls back to the key below, which is no worse than the console did before.
            }
            english = loaded;
        }
        String format = english.get(key);
        if(format == null)
            return key;
        try{
            return String.format(format, args);
        }catch(IllegalFormatException e){
            return format;
        }
    }
}
