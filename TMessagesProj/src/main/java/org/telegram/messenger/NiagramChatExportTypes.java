package org.telegram.messenger;
import org.telegram.tgnet.TLRPC;
/** Static type references are rewritten correctly by R8; runtime class names are not export data. */
public final class NiagramChatExportTypes {
    private NiagramChatExportTypes(){}
    public static String entity(TLRPC.MessageEntity value){
        if(value instanceof TLRPC.TL_messageEntityTextUrl)return "TextUrl";
        if(value instanceof TLRPC.TL_messageEntityBotCommand)return "BotCommand";
        if(value instanceof TLRPC.TL_messageEntityEmail)return "Email";
        if(value instanceof TLRPC.TL_messageEntityPre)return "Pre";
        if(value instanceof TLRPC.TL_messageEntityUnknown)return "Unknown";
        if(value instanceof TLRPC.TL_messageEntityUrl)return "Url";
        if(value instanceof TLRPC.TL_messageEntityItalic)return "Italic";
        if(value instanceof TLRPC.TL_messageEntityMention)return "Mention";
        if(value instanceof TLRPC.TL_messageEntitySpoiler)return "Spoiler";
        if(value instanceof TLRPC.TL_messageEntityCashtag)return "Cashtag";
        if(value instanceof TLRPC.TL_messageEntityBold)return "Bold";
        if(value instanceof TLRPC.TL_messageEntityHashtag)return "Hashtag";
        if(value instanceof TLRPC.TL_messageEntityCode)return "Code";
        if(value instanceof TLRPC.TL_messageEntityStrike)return "Strike";
        if(value instanceof TLRPC.TL_messageEntityBlockquote)return "Blockquote";
        if(value instanceof TLRPC.TL_messageEntityUnderline)return "Underline";
        if(value instanceof TLRPC.TL_messageEntityBankCard)return "BankCard";
        if(value instanceof TLRPC.TL_messageEntityTonAddress)return "TonAddress";
        if(value instanceof TLRPC.TL_messageEntityPhone)return "Phone";
        if(value instanceof TLRPC.TL_messageEntityMentionName)return "MentionName";
        if(value instanceof TLRPC.TL_messageEntityCustomEmoji)return "CustomEmoji";
        if(value instanceof TLRPC.TL_messageEntityFormattedDate)return "FormattedDate";
        if(value instanceof TLRPC.TL_messageEntityDiffInsert)return "DiffInsert";
        if(value instanceof TLRPC.TL_messageEntityDiffReplace)return "DiffReplace";
        if(value instanceof TLRPC.TL_messageEntityDiffDelete)return "DiffDelete";
        return "Unknown";
    }
    public static String media(TLRPC.MessageMedia value){
        if(value instanceof TLRPC.TL_messageMediaAudio_layer45)return "Audio_layer45";
        if(value instanceof TLRPC.TL_messageMediaInvoice)return "Invoice";
        if(value instanceof TLRPC.TL_messageMediaUnsupported)return "Unsupported";
        if(value instanceof TLRPC.TL_messageMediaEmpty)return "Empty";
        if(value instanceof TLRPC.TL_messageMediaVenue)return "Venue";
        if(value instanceof TLRPC.TL_messageMediaVenue_layer71)return "Venue_layer71";
        if(value instanceof TLRPC.TL_messageMediaDocument)return "Document";
        if(value instanceof TLRPC.TL_messageMediaPhoto)return "Photo";
        if(value instanceof TLRPC.TL_messageMediaPoll)return "Poll";
        if(value instanceof TLRPC.TL_messageMediaGeoLive)return "GeoLive";
        if(value instanceof TLRPC.TL_messageMediaGame)return "Game";
        if(value instanceof TLRPC.TL_messageMediaVideo_layer45)return "Video_layer45";
        if(value instanceof TLRPC.TL_messageMediaContact)return "Contact";
        if(value instanceof TLRPC.TL_messageMediaVideoStream)return "VideoStream";
        if(value instanceof TLRPC.TL_messageMediaDice)return "Dice";
        if(value instanceof TLRPC.TL_messageMediaGeo)return "Geo";
        if(value instanceof TLRPC.TL_messageMediaWebPage)return "WebPage";
        if(value instanceof TLRPC.TL_messageMediaStory)return "Story";
        if(value instanceof TLRPC.TL_messageMediaStory_layer162)return "Story_layer162";
        if(value instanceof TLRPC.TL_messageMediaGiveawayResults)return "GiveawayResults";
        if(value instanceof TLRPC.TL_messageMediaGiveaway)return "Giveaway";
        if(value instanceof TLRPC.TL_messageMediaPaidMedia)return "PaidMedia";
        if(value instanceof TLRPC.TL_messageMediaToDo)return "ToDo";
        if(value instanceof TLRPC.TL_messageMediaWidget)return "Widget";
        return "Unknown";
    }
}
