package com.supermartijn642.movingelevators.commands;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

import java.util.Locale;

/**
 * Reads a command's arguments front to back. The {@code /elevator} subcommands take positions,
 * numbers and keyword options in varying mixes, and walking a cursor keeps each of them a plain
 * sequence of "read this, then that" rather than a page of index arithmetic.
 * <p>
 * Created for the Mica Technologies fork.
 */
final class Words {

    private final ICommandSender sender;
    private final String[] args;
    private int index;

    Words(ICommandSender sender, String[] args, int start){
        this.sender = sender;
        this.args = args;
        this.index = start;
    }

    boolean hasNext(){
        return this.index < this.args.length;
    }

    /** The next word, lower-cased, without consuming it; null at the end. */
    String peek(){
        return this.hasNext() ? this.args[this.index].toLowerCase(Locale.ROOT) : null;
    }

    /** The next word as typed. */
    String next() throws CommandException{
        if(!this.hasNext())
            throw new WrongUsageException(Replies.usage(this.sender));
        return this.args[this.index++];
    }

    /** Consumes the next word if it is {@code word}, ignoring case. */
    boolean take(String word){
        if(word.equals(this.peek())){
            this.index++;
            return true;
        }
        return false;
    }

    /** Every remaining word, joined with spaces. Empty at the end. */
    String rest(){
        StringBuilder builder = new StringBuilder();
        while(this.hasNext())
            builder.append(builder.length() == 0 ? "" : " ").append(this.args[this.index++]);
        return builder.toString();
    }

    /** Three coordinates, which may be relative to the sender. */
    BlockPos pos() throws CommandException{
        if(this.index + 3 > this.args.length)
            throw new WrongUsageException(Replies.usage(this.sender));
        BlockPos pos = CommandBase.parseBlockPos(this.sender, this.args, this.index, false);
        this.index += 3;
        return pos;
    }

    /** One horizontal coordinate, which may be relative to the sender. */
    int coordinate(double base) throws CommandException{
        return MathHelper.floor(CommandBase.parseCoordinate(base, this.next(), false).getResult());
    }

    int integer(int min, int max) throws CommandException{
        return CommandBase.parseInt(this.next(), min, max);
    }

    double decimal(double min, double max) throws CommandException{
        return CommandBase.parseDouble(this.next(), min, max);
    }

    /** The next word as a horizontal direction, or a failure naming it. */
    EnumFacing horizontal() throws CommandException{
        String word = this.next();
        EnumFacing facing = horizontal(word);
        if(facing == null)
            throw Replies.failure(this.sender, "not_a_direction", word);
        return facing;
    }

    /** {@code word} as a horizontal direction, or null when it is not one. */
    static EnumFacing horizontal(String word){
        EnumFacing facing = EnumFacing.byName(word.toLowerCase(Locale.ROOT));
        return facing == null || facing.getAxis() == EnumFacing.Axis.Y ? null : facing;
    }
}
