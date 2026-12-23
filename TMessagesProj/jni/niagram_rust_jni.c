#include <jni.h>
#include <stddef.h>
#include <stdint.h>

extern uint32_t niagram_rust_abi_version(void);
extern const char *niagram_rust_engine_tag(void);
extern uint16_t *niagram_rust_normalize_transcript_utf16_alloc(const uint16_t *input, size_t len, size_t *out_len);
extern uint16_t *niagram_rust_mask_zalgo_utf16_alloc(const uint16_t *input, size_t len, size_t *out_len);
extern void niagram_rust_free_u16(uint16_t *ptr, size_t len);
extern int32_t niagram_rust_should_send_silently(int32_t policy, int32_t ghost_active_flags);
extern int32_t niagram_rust_resolve_send_notify(int32_t policy, int32_t ghost_active_flags, int32_t manual_choice, int32_t is_self_chat, int32_t is_channel_silent_pref);
extern int64_t niagram_rust_draft_fingerprint_utf16(const uint16_t *input, size_t len, int64_t extra);
extern int32_t niagram_rust_can_apply_draft_result(
    int32_t req_account, int64_t req_dialog, int32_t req_login, int64_t req_revision, int64_t req_snapshot_hash,
    int32_t cur_account, int64_t cur_dialog, int32_t cur_login, int64_t cur_revision, int64_t cur_snapshot_hash,
    int32_t is_active
);
extern int32_t niagram_rust_resolve_double_tap_route(
    int32_t action, int32_t has_ordinary_message, int32_t can_react_quick, int32_t can_open_menu,
    int32_t can_translate, int32_t can_translate_ai, int32_t can_reply, int32_t can_save,
    int32_t can_repost, int32_t can_repeat_copy, int32_t can_edit, int32_t is_todo,
    int32_t can_delete, int32_t can_read_receipt
);
extern int64_t niagram_rust_compute_ios_input_geometry(
    int32_t enabled, int32_t is_normal, int32_t send_width, int32_t default_height,
    int32_t min_input_height, int32_t left_inset, int32_t extra_pad, int32_t has_draft_translate
);
extern int32_t niagram_rust_should_confirm_link(
    int32_t is_internal_url, int32_t ask, int32_t is_mailto,
    int32_t must_not_confirm_native, int32_t skip_ordinary, int32_t confirm_all
);
extern int32_t niagram_rust_should_show_url_in_alert(
    int32_t is_punycode, int32_t is_mailto, int32_t must_not_confirm_native,
    int32_t skip_ordinary, int32_t confirm_all
);
extern int64_t niagram_rust_classify_round_id(int64_t user_id);
extern int32_t niagram_rust_compare_contacts_by_id_age(int64_t id_a, int64_t id_b);
extern int32_t niagram_rust_compare_contacts_by_round_id(int64_t id_a, int64_t id_b);
extern uint16_t *niagram_rust_format_contact_export_row_utf16_alloc(
    int32_t format, int32_t rank, int64_t user_id,
    const uint16_t *name, size_t name_len,
    const uint16_t *username, size_t username_len,
    const uint16_t *phone, size_t phone_len,
    int32_t is_premium, size_t *out_len
);
extern uint8_t *niagram_rust_downsample_pcm16_to_16k_alloc(const uint8_t *input, size_t len, int32_t sample_rate, size_t *out_len);
extern void niagram_rust_free_u8(uint8_t *ptr, size_t len);

JNIEXPORT jint JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeAbiVersion(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return (jint) niagram_rust_abi_version();
}

JNIEXPORT jstring JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeEngineTag(JNIEnv *env, jclass clazz) {
    (void) clazz;
    const char *tag = niagram_rust_engine_tag();
    return tag != NULL ? (*env)->NewStringUTF(env, tag) : NULL;
}

JNIEXPORT jstring JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeNormalizeTranscript(JNIEnv *env, jclass clazz, jstring text) {
    (void) clazz;
    if (text == NULL) {
        return NULL;
    }
    jsize len = (*env)->GetStringLength(env, text);
    if (len <= 0) {
        return text;
    }
    const jchar *chars = (*env)->GetStringChars(env, text, NULL);
    if (chars == NULL) {
        return text;
    }
    size_t out_len = 0;
    uint16_t *normalized = niagram_rust_normalize_transcript_utf16_alloc((const uint16_t *) chars, (size_t) len, &out_len);
    (*env)->ReleaseStringChars(env, text, chars);
    if (normalized == NULL) {
        return text;
    }
    jstring result = (*env)->NewString(env, (const jchar *) normalized, (jsize) out_len);
    niagram_rust_free_u16(normalized, out_len);
    return result != NULL ? result : text;
}

JNIEXPORT jstring JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeMaskZalgo(JNIEnv *env, jclass clazz, jstring text) {
    (void) clazz;
    if (text == NULL) {
        return NULL;
    }
    jsize len = (*env)->GetStringLength(env, text);
    if (len < 4 || len > 2048) {
        return text;
    }
    const jchar *chars = (*env)->GetStringChars(env, text, NULL);
    if (chars == NULL) {
        return text;
    }
    size_t out_len = 0;
    uint16_t *masked = niagram_rust_mask_zalgo_utf16_alloc((const uint16_t *) chars, (size_t) len, &out_len);
    (*env)->ReleaseStringChars(env, text, chars);
    if (masked == NULL) {
        return text;
    }
    jstring result = (*env)->NewString(env, (const jchar *) masked, (jsize) out_len);
    niagram_rust_free_u16(masked, out_len);
    return result != NULL ? result : text;
}

JNIEXPORT jboolean JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeShouldSendSilently(JNIEnv *env, jclass clazz, jint policy, jint ghostActiveFlags) {
    (void) env;
    (void) clazz;
    return niagram_rust_should_send_silently((int32_t) policy, (int32_t) ghostActiveFlags) != 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeResolveSendNotify(
    JNIEnv *env,
    jclass clazz,
    jint policy,
    jint ghostActiveFlags,
    jint manualChoice,
    jboolean isSelfChat,
    jboolean isChannelSilentPref
) {
    (void) env;
    (void) clazz;
    return niagram_rust_resolve_send_notify(
        (int32_t) policy,
        (int32_t) ghostActiveFlags,
        (int32_t) manualChoice,
        isSelfChat == JNI_TRUE ? 1 : 0,
        isChannelSilentPref == JNI_TRUE ? 1 : 0
    ) != 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeDraftFingerprint(JNIEnv *env, jclass clazz, jstring text, jlong extra) {
    (void) clazz;
    if (text == NULL) {
        return (jlong) niagram_rust_draft_fingerprint_utf16(NULL, 0, (int64_t) extra);
    }
    jsize len = (*env)->GetStringLength(env, text);
    if (len <= 0) {
        return (jlong) niagram_rust_draft_fingerprint_utf16(NULL, 0, (int64_t) extra);
    }
    const jchar *chars = (*env)->GetStringChars(env, text, NULL);
    if (chars == NULL) {
        return 0;
    }
    int64_t fp = niagram_rust_draft_fingerprint_utf16((const uint16_t *) chars, (size_t) len, (int64_t) extra);
    (*env)->ReleaseStringChars(env, text, chars);
    return (jlong) fp;
}

JNIEXPORT jboolean JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeCanApplyDraftResult(
    JNIEnv *env,
    jclass clazz,
    jint reqAccount,
    jlong reqDialog,
    jint reqLogin,
    jlong reqRevision,
    jlong reqSnapshotHash,
    jint curAccount,
    jlong curDialog,
    jint curLogin,
    jlong curRevision,
    jlong curSnapshotHash,
    jboolean active
) {
    (void) env;
    (void) clazz;
    return niagram_rust_can_apply_draft_result(
        (int32_t) reqAccount,
        (int64_t) reqDialog,
        (int32_t) reqLogin,
        (int64_t) reqRevision,
        (int64_t) reqSnapshotHash,
        (int32_t) curAccount,
        (int64_t) curDialog,
        (int32_t) curLogin,
        (int64_t) curRevision,
        (int64_t) curSnapshotHash,
        active == JNI_TRUE ? 1 : 0
    ) != 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeResolveDoubleTapRoute(
    JNIEnv *env,
    jclass clazz,
    jint action,
    jboolean hasOrdinaryMessage,
    jboolean canReactQuick,
    jboolean canOpenMenu,
    jboolean canTranslate,
    jboolean canTranslateAi,
    jboolean canReply,
    jboolean canSave,
    jboolean canRepost,
    jboolean canRepeatCopy,
    jboolean canEdit,
    jboolean isTodo,
    jboolean canDelete,
    jboolean canReadReceipt
) {
    (void) env;
    (void) clazz;
    return (jint) niagram_rust_resolve_double_tap_route(
        (int32_t) action,
        hasOrdinaryMessage == JNI_TRUE ? 1 : 0,
        canReactQuick == JNI_TRUE ? 1 : 0,
        canOpenMenu == JNI_TRUE ? 1 : 0,
        canTranslate == JNI_TRUE ? 1 : 0,
        canTranslateAi == JNI_TRUE ? 1 : 0,
        canReply == JNI_TRUE ? 1 : 0,
        canSave == JNI_TRUE ? 1 : 0,
        canRepost == JNI_TRUE ? 1 : 0,
        canRepeatCopy == JNI_TRUE ? 1 : 0,
        canEdit == JNI_TRUE ? 1 : 0,
        isTodo == JNI_TRUE ? 1 : 0,
        canDelete == JNI_TRUE ? 1 : 0,
        canReadReceipt == JNI_TRUE ? 1 : 0
    );
}

JNIEXPORT jlong JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeComputeIosInputGeometry(
    JNIEnv *env,
    jclass clazz,
    jboolean enabled,
    jboolean isNormal,
    jint sendWidth,
    jint defaultHeight,
    jint minInputHeight,
    jint leftInset,
    jint extraPad,
    jboolean hasDraftTranslate
) {
    (void) env;
    (void) clazz;
    return (jlong) niagram_rust_compute_ios_input_geometry(
        enabled == JNI_TRUE ? 1 : 0,
        isNormal == JNI_TRUE ? 1 : 0,
        (int32_t) sendWidth,
        (int32_t) defaultHeight,
        (int32_t) minInputHeight,
        (int32_t) leftInset,
        (int32_t) extraPad,
        hasDraftTranslate == JNI_TRUE ? 1 : 0
    );
}

JNIEXPORT jboolean JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeShouldConfirmLink(
    JNIEnv *env,
    jclass clazz,
    jboolean isInternalUrl,
    jboolean ask,
    jboolean isMailto,
    jboolean mustNotConfirmNative,
    jboolean skipOrdinary,
    jboolean confirmAll
) {
    (void) env;
    (void) clazz;
    return niagram_rust_should_confirm_link(
        isInternalUrl == JNI_TRUE ? 1 : 0,
        ask == JNI_TRUE ? 1 : 0,
        isMailto == JNI_TRUE ? 1 : 0,
        mustNotConfirmNative == JNI_TRUE ? 1 : 0,
        skipOrdinary == JNI_TRUE ? 1 : 0,
        confirmAll == JNI_TRUE ? 1 : 0
    ) != 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeShouldShowUrlInAlert(
    JNIEnv *env,
    jclass clazz,
    jboolean isPunycode,
    jboolean isMailto,
    jboolean mustNotConfirmNative,
    jboolean skipOrdinary,
    jboolean confirmAll
) {
    (void) env;
    (void) clazz;
    return niagram_rust_should_show_url_in_alert(
        isPunycode == JNI_TRUE ? 1 : 0,
        isMailto == JNI_TRUE ? 1 : 0,
        mustNotConfirmNative == JNI_TRUE ? 1 : 0,
        skipOrdinary == JNI_TRUE ? 1 : 0,
        confirmAll == JNI_TRUE ? 1 : 0
    ) != 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeClassifyRoundId(
    JNIEnv *env,
    jclass clazz,
    jlong userId
) {
    (void) env;
    (void) clazz;
    return (jlong) niagram_rust_classify_round_id((int64_t) userId);
}

JNIEXPORT jint JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeCompareContactsByIdAge(
    JNIEnv *env,
    jclass clazz,
    jlong idA,
    jlong idB
) {
    (void) env;
    (void) clazz;
    return (jint) niagram_rust_compare_contacts_by_id_age((int64_t) idA, (int64_t) idB);
}

JNIEXPORT jint JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeCompareContactsByRoundId(
    JNIEnv *env,
    jclass clazz,
    jlong idA,
    jlong idB
) {
    (void) env;
    (void) clazz;
    return (jint) niagram_rust_compare_contacts_by_round_id((int64_t) idA, (int64_t) idB);
}

JNIEXPORT jstring JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeFormatContactExportRow(
    JNIEnv *env,
    jclass clazz,
    jint format,
    jint rank,
    jlong userId,
    jstring name,
    jstring username,
    jstring phone,
    jboolean isPremium
) {
    (void) clazz;
    jsize name_len = name != NULL ? (*env)->GetStringLength(env, name) : 0;
    jsize uname_len = username != NULL ? (*env)->GetStringLength(env, username) : 0;
    jsize phone_len = phone != NULL ? (*env)->GetStringLength(env, phone) : 0;
    const jchar *name_chars = name_len > 0 ? (*env)->GetStringChars(env, name, NULL) : NULL;
    const jchar *uname_chars = uname_len > 0 ? (*env)->GetStringChars(env, username, NULL) : NULL;
    const jchar *phone_chars = phone_len > 0 ? (*env)->GetStringChars(env, phone, NULL) : NULL;
    size_t out_len = 0;
    uint16_t *row = niagram_rust_format_contact_export_row_utf16_alloc(
        (int32_t) format,
        (int32_t) rank,
        (int64_t) userId,
        (const uint16_t *) name_chars,
        name_chars != NULL ? (size_t) name_len : 0,
        (const uint16_t *) uname_chars,
        uname_chars != NULL ? (size_t) uname_len : 0,
        (const uint16_t *) phone_chars,
        phone_chars != NULL ? (size_t) phone_len : 0,
        isPremium == JNI_TRUE ? 1 : 0,
        &out_len
    );
    if (name_chars != NULL) (*env)->ReleaseStringChars(env, name, name_chars);
    if (uname_chars != NULL) (*env)->ReleaseStringChars(env, username, uname_chars);
    if (phone_chars != NULL) (*env)->ReleaseStringChars(env, phone, phone_chars);
    if (row == NULL) {
        return (*env)->NewStringUTF(env, "");
    }
    jstring result = (*env)->NewString(env, (const jchar *) row, (jsize) out_len);
    niagram_rust_free_u16(row, out_len);
    return result != NULL ? result : (*env)->NewStringUTF(env, "");
}

JNIEXPORT jbyteArray JNICALL Java_org_telegram_messenger_NiagramRustBridge_nativeDownsamplePcm16To16k(
    JNIEnv *env,
    jclass clazz,
    jbyteArray pcm,
    jint length,
    jint sampleRate
) {
    (void) clazz;
    if (pcm == NULL || length < 2 || sampleRate < 16000) {
        return NULL;
    }
    jsize arr_len = (*env)->GetArrayLength(env, pcm);
    if (arr_len < 2) {
        return NULL;
    }
    size_t bounded = (size_t) (length < arr_len ? length : arr_len);
    jbyte *bytes = (*env)->GetByteArrayElements(env, pcm, NULL);
    if (bytes == NULL) {
        return NULL;
    }
    size_t out_len = 0;
    uint8_t *out = niagram_rust_downsample_pcm16_to_16k_alloc((const uint8_t *) bytes, bounded, (int32_t) sampleRate, &out_len);
    (*env)->ReleaseByteArrayElements(env, pcm, bytes, JNI_ABORT);
    if (out == NULL || out_len == 0) {
        return NULL;
    }
    jbyteArray result = (*env)->NewByteArray(env, (jsize) out_len);
    if (result != NULL) {
        (*env)->SetByteArrayRegion(env, result, 0, (jsize) out_len, (const jbyte *) out);
    }
    niagram_rust_free_u8(out, out_len);
    return result;
}
