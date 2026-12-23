package org.telegram.tgnet;

import java.util.ArrayList;
import java.util.List;

/** Telegram account.invalidateSignInCodes request body. */
public final class NiagramInvalidateSignInCodes extends TLObject {
    public static final int CONSTRUCTOR = 0xca8ae8ba;
    private final ArrayList<String> codes;

    public NiagramInvalidateSignInCodes(List<String> codes) {
        if (codes == null) throw new IllegalArgumentException("Missing codes");
        this.codes = new ArrayList<>(codes.size());
        for (String code : codes) {
            if (code == null || code.length() < 5 || code.length() > 7) throw new IllegalArgumentException("Invalid normalized code");
            for (int i = 0; i < code.length(); i++) {
                if (code.charAt(i) < '0' || code.charAt(i) > '9') throw new IllegalArgumentException("Invalid normalized code");
            }
            this.codes.add(code);
        }
    }

    @Override public void serializeToStream(OutputSerializedData stream) {
        stream.writeInt32(CONSTRUCTOR);
        Vector.serializeString(stream, codes);
    }

    @Override public TLObject deserializeResponse(InputSerializedData stream, int constructor, boolean exception) {
        return TLRPC.Bool.TLdeserialize(stream, constructor, exception);
    }
}
