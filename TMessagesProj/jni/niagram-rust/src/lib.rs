//! Niagram native Rust core bundle:
//! - Links Telegram's `tinyasr` and `tinylid` for offline on-device speech dictation/transcription.
//! - Provides the foundational Rust module (`niagram_rust_*`) for custom Niagram capabilities.

extern crate tinyasr;
extern crate tinylid;

use std::ffi::{CStr, CString, c_char};
use std::mem;
use std::ptr;
use std::slice;

const NIAGRAM_RUST_ABI_VERSION: u32 = 7;
static NIAGRAM_RUST_ENGINE_TAG: &[u8] =
    b"niagram-rust/0.7.0 (tinyasr+tinylid+transcript+zalgo+policy+input+contacts+pcm)\0";

/// Returns the ABI version of the Niagram native Rust core.
#[unsafe(no_mangle)]
pub extern "C" fn niagram_rust_abi_version() -> u32 {
    NIAGRAM_RUST_ABI_VERSION
}

/// Returns a static NUL-terminated ASCII identifier describing the active Rust core.
#[unsafe(no_mangle)]
pub extern "C" fn niagram_rust_engine_tag() -> *const c_char {
    NIAGRAM_RUST_ENGINE_TAG.as_ptr().cast::<c_char>()
}

#[inline]
fn is_arabic_letter(c: char) -> bool {
    c.is_alphabetic()
        && matches!(
            c as u32,
            0x0600..=0x06FF | 0x0750..=0x077F | 0x08A0..=0x08FF | 0xFB50..=0xFDFF | 0xFE70..=0xFEFF
        )
}

#[inline]
fn is_horiz_ws(c: char) -> bool {
    matches!(c, ' ' | '\t' | '\u{00A0}')
}

#[inline]
fn is_sentence_punct(c: char) -> bool {
    matches!(c, ',' | '.' | '!' | '?' | ';' | ':' | '،' | '؛' | '؟')
}

/// Unicode combining mark check (`Mn` / `Mc` / `Me` major blocks) matching Java `\p{M}`.
#[inline]
fn is_combining_mark(c: char) -> bool {
    matches!(
        c as u32,
        0x0300..=0x036F
            | 0x0483..=0x0489
            | 0x0591..=0x05BD
            | 0x05BF
            | 0x05C1..=0x05C2
            | 0x05C4..=0x05C5
            | 0x05C7
            | 0x0610..=0x061A
            | 0x064B..=0x065F
            | 0x0670
            | 0x06D6..=0x06DC
            | 0x06DF..=0x06E4
            | 0x06E7..=0x06E8
            | 0x06EA..=0x06ED
            | 0x0711
            | 0x0730..=0x074A
            | 0x0900..=0x0903
            | 0x093A..=0x094F
            | 0x0951..=0x0957
            | 0x0962..=0x0963
            | 0x0E31
            | 0x0E34..=0x0E3A
            | 0x0E47..=0x0E4E
            | 0x1AB0..=0x1AFF
            | 0x1DC0..=0x1DFF
            | 0x20D0..=0x20FF
            | 0xFE00..=0xFE0F
            | 0xFE20..=0xFE2F
            | 0xE0100..=0xE01EF
    )
}

#[inline]
fn is_variation_selector(c: char) -> bool {
    let cp = c as u32;
    cp == 0xFE0E || cp == 0xFE0F || (0xE0100..=0xE01EF).contains(&cp)
}

/// Replaces runs of 4+ consecutive combining marks with zero-width space (`U+200B`) per UTF-16 code unit,
/// preserving exact UTF-16 offsets and leaving emoji variation selectors intact. Returns `None` if unmodified.
pub fn mask_zalgo_utf16(units: &[u16]) -> Option<Vec<u16>> {
    if units.len() < 4 || units.len() > 2048 {
        return None;
    }

    let mut out: Option<Vec<u16>> = None;
    let mut i = 0usize;
    while i < units.len() {
        let first = units[i];
        let (cp_len, is_mark) = if (0xD800..=0xDBFF).contains(&first)
            && i + 1 < units.len()
            && (0xDC00..=0xDFFF).contains(&units[i + 1])
        {
            let cp = 0x10000 + (((first as u32 - 0xD800) << 10) | (units[i + 1] as u32 - 0xDC00));
            let m = char::from_u32(cp).is_some_and(is_combining_mark);
            (2usize, m)
        } else {
            let m = char::from_u32(first as u32).is_some_and(is_combining_mark);
            (1usize, m)
        };

        if !is_mark {
            i += cp_len;
            continue;
        }

        let run_start = i;
        let mut mark_count = 0usize;
        let mut j = i;
        while j < units.len() {
            let u = units[j];
            let (step, next_mark) = if (0xD800..=0xDBFF).contains(&u)
                && j + 1 < units.len()
                && (0xDC00..=0xDFFF).contains(&units[j + 1])
            {
                let cp = 0x10000 + (((u as u32 - 0xD800) << 10) | (units[j + 1] as u32 - 0xDC00));
                (2usize, char::from_u32(cp).is_some_and(is_combining_mark))
            } else {
                (1usize, char::from_u32(u as u32).is_some_and(is_combining_mark))
            };
            if !next_mark {
                break;
            }
            mark_count += 1;
            j += step;
        }

        if mark_count >= 4 {
            let buf = out.get_or_insert_with(|| units.to_vec());
            let mut k = run_start;
            while k < j {
                let u = units[k];
                let (step, ch_opt) = if (0xD800..=0xDBFF).contains(&u)
                    && k + 1 < j
                    && (0xDC00..=0xDFFF).contains(&units[k + 1])
                {
                    let cp =
                        0x10000 + (((u as u32 - 0xD800) << 10) | (units[k + 1] as u32 - 0xDC00));
                    (2usize, char::from_u32(cp))
                } else {
                    (1usize, char::from_u32(u as u32))
                };
                if !ch_opt.is_some_and(is_variation_selector) {
                    for slot in &mut buf[k..k + step] {
                        *slot = 0x200B;
                    }
                }
                k += step;
            }
        }
        i = j;
    }

    out
}

/// Normalizes ASR/LLM voice-note transcripts: collapses excess whitespace, preserves paragraph breaks,
/// removes spaces before punctuation, localizes Persian/Arabic `,`/`;`/`?`, and repairs missing spaces after punctuation.
pub fn normalize_transcript(input: &str) -> String {
    let normalized_newlines = input.replace("\r\n", "\n").replace('\r', "\n");
    let mut paragraphs = Vec::new();
    let mut cur_line = String::new();
    let mut empty_run = 0usize;

    for raw_line in normalized_newlines.split('\n') {
        let mut line = String::with_capacity(raw_line.len());
        let mut pending_space = false;
        for ch in raw_line.chars() {
            if is_horiz_ws(ch) {
                if !line.is_empty() {
                    pending_space = true;
                }
                continue;
            }
            if is_sentence_punct(ch) {
                pending_space = false;
                line.push(ch);
            } else {
                if pending_space {
                    line.push(' ');
                    pending_space = false;
                }
                line.push(ch);
            }
        }
        if line.is_empty() {
            if !paragraphs.is_empty() {
                empty_run += 1;
            }
        } else {
            if !paragraphs.is_empty() {
                let breaks = if empty_run > 0 { 2 } else { 1 };
                for _ in 0..breaks {
                    cur_line.push('\n');
                }
                empty_run = 0;
            }
            paragraphs.push(format_line(&line));
            cur_line.push_str(paragraphs.last().map(String::as_str).unwrap_or(""));
        }
    }
    cur_line
}

fn format_line(line: &str) -> String {
    let chars: Vec<char> = line.chars().collect();
    let mut out = String::with_capacity(line.len() + 8);
    let mut in_url = false;

    for i in 0..chars.len() {
        let mut ch = chars[i];
        let prev = if i > 0 { Some(chars[i - 1]) } else { None };
        let next = chars.get(i + 1).copied();

        if i + 2 < chars.len() && chars[i] == ':' && chars[i + 1] == '/' && chars[i + 2] == '/' {
            in_url = true;
        } else if ch == ' ' {
            in_url = false;
        }

        if matches!(ch, ',' | ';' | '?') && !in_url {
            let prev_ar = prev.is_some_and(is_arabic_letter);
            let next_ar = next.is_some_and(is_arabic_letter);
            let both_digits = prev.is_some_and(|p| p.is_ascii_digit())
                && next.is_some_and(|n| n.is_ascii_digit());
            if !both_digits
                && (prev_ar || (prev.is_some_and(|p| !p.is_ascii_alphanumeric()) && next_ar))
            {
                ch = match ch {
                    ',' => '،',
                    ';' => '؛',
                    '?' => '؟',
                    _ => ch,
                };
            }
        }

        out.push(ch);

        if is_sentence_punct(ch) && !in_url {
            if let Some(n) = next {
                let numeric_join = matches!(ch, '.' | ':' | ',' | '،')
                    && prev.is_some_and(|p| p.is_ascii_digit())
                    && n.is_ascii_digit();
                let url_slash = ch == ':' && n == '/';
                let needs_space = !n.is_whitespace()
                    && !is_sentence_punct(n)
                    && !matches!(n, ')' | ']' | '}' | '"' | '\'' | '»')
                    && !numeric_join
                    && !url_slash
                    && (n.is_alphabetic() || n.is_ascii_digit());
                if needs_space {
                    out.push(' ');
                }
            }
        }
    }
    out
}

fn alloc_boxed_u16(vec: Vec<u16>, out_len: *mut usize) -> *mut u16 {
    let mut boxed = vec.into_boxed_slice();
    let len = boxed.len();
    let ptr = boxed.as_mut_ptr();
    mem::forget(boxed);
    if !out_len.is_null() {
        unsafe {
            *out_len = len;
        }
    }
    ptr
}

/// Allocates a normalized UTF-8 C string for `input`; caller must free with `niagram_rust_free_string`.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn niagram_rust_normalize_transcript_alloc(input: *const c_char) -> *mut c_char {
    if input.is_null() {
        return ptr::null_mut();
    }
    let Ok(text) = unsafe { CStr::from_ptr(input) }.to_str() else {
        return ptr::null_mut();
    };
    let normalized = normalize_transcript(text);
    CString::new(normalized).map_or(ptr::null_mut(), CString::into_raw)
}

/// Normalizes a UTF-16 buffer (safe for emoji and surrogate pairs). Caller frees with `niagram_rust_free_u16`.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn niagram_rust_normalize_transcript_utf16_alloc(
    input: *const u16,
    len: usize,
    out_len: *mut usize,
) -> *mut u16 {
    if input.is_null() || len == 0 {
        return ptr::null_mut();
    }
    let units = unsafe { slice::from_raw_parts(input, len) };
    let text: String = char::decode_utf16(units.iter().copied())
        .map(|r| r.unwrap_or(char::REPLACEMENT_CHARACTER))
        .collect();
    let out: Vec<u16> = normalize_transcript(&text).encode_utf16().collect();
    alloc_boxed_u16(out, out_len)
}

/// Masks excessive combining marks in UTF-16; returns null when no masking was needed (zero extra Java copy).
#[unsafe(no_mangle)]
pub unsafe extern "C" fn niagram_rust_mask_zalgo_utf16_alloc(
    input: *const u16,
    len: usize,
    out_len: *mut usize,
) -> *mut u16 {
    if input.is_null() || len < 4 {
        return ptr::null_mut();
    }
    let units = unsafe { slice::from_raw_parts(input, len) };
    match mask_zalgo_utf16(units) {
        Some(masked) => alloc_boxed_u16(masked, out_len),
        None => ptr::null_mut(),
    }
}

/// Frees a C string previously returned by `niagram_rust_normalize_transcript_alloc`.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn niagram_rust_free_string(ptr_str: *mut c_char) {
    if !ptr_str.is_null() {
        unsafe {
            drop(CString::from_raw(ptr_str));
        }
    }
}

/// Frees a UTF-16 buffer previously returned by `niagram_rust_*_utf16_alloc`.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn niagram_rust_free_u16(ptr_buf: *mut u16, len: usize) {
    if !ptr_buf.is_null() && len > 0 {
        unsafe {
            drop(Box::from_raw(slice::from_raw_parts_mut(ptr_buf, len)));
        }
    }
}

pub const SILENT_POLICY_NEVER: i32 = 0;
pub const SILENT_POLICY_ALWAYS: i32 = 1;
pub const SILENT_POLICY_WHEN_GHOST_ACTIVE: i32 = 2;
pub const GHOST_FIVE_CONTROLS_MASK: i32 = 0x1F;
pub const MANUAL_SOUND_AUTO: i32 = 0;
pub const MANUAL_SOUND_SILENT: i32 = 1;
pub const MANUAL_SOUND_LOUD: i32 = 2;

/// Evaluates Niagram's 3-state silent-send policy against the 5 Ghost Mode control flags.
#[inline]
pub fn should_send_silently(policy: i32, ghost_active_flags: i32) -> bool {
    policy == SILENT_POLICY_ALWAYS
        || (policy == SILENT_POLICY_WHEN_GHOST_ACTIVE
            && (ghost_active_flags & GHOST_FIVE_CONTROLS_MASK) != 0)
}

/// Resolves final `notify` (`true` = send with sound, `false` = silent) across default policy,
/// broadcast-channel mute state, Saved Messages, and explicit per-message manual choice.
/// Explicit manual selection always overrides default silent policy.
#[inline]
pub fn resolve_send_notify(
    policy: i32,
    ghost_active_flags: i32,
    manual_choice: i32,
    is_self_chat: bool,
    is_channel_silent_pref: bool,
) -> bool {
    match manual_choice {
        MANUAL_SOUND_SILENT => false,
        MANUAL_SOUND_LOUD => true,
        _ => {
            if is_self_chat {
                true
            } else if is_channel_silent_pref {
                false
            } else {
                !should_send_silently(policy, ghost_active_flags)
            }
        }
    }
}

pub const DT_ROUTE_NONE: i32 = 0;
pub const DT_ROUTE_REACT: i32 = 1;
pub const DT_ROUTE_MENU: i32 = 2;
pub const DT_ROUTE_TRANSLATE: i32 = 3;
pub const DT_ROUTE_REPLY: i32 = 4;
pub const DT_ROUTE_SAVE: i32 = 5;
pub const DT_ROUTE_REPOST: i32 = 6;
pub const DT_ROUTE_REPEAT_COPY: i32 = 7;
pub const DT_ROUTE_EDIT: i32 = 8;
pub const DT_ROUTE_AI_TRANSLATE: i32 = 9;
pub const DT_ROUTE_DELETE: i32 = 10;
pub const DT_ROUTE_READ: i32 = 11;
pub const DT_ROUTE_EDIT_TODO: i32 = 12;

/// Resolves the double-tap action route and enforces strict per-action eligibility so ineligible
/// messages never hijack single taps with the double-tap delay or fail silently.
#[allow(clippy::too_many_arguments)]
pub fn resolve_double_tap_route(
    action: i32,
    has_ordinary_message: bool,
    can_react_quick: bool,
    can_open_menu: bool,
    can_translate: bool,
    can_translate_ai: bool,
    can_reply: bool,
    can_save: bool,
    can_repost: bool,
    can_repeat_copy: bool,
    can_edit: bool,
    is_todo: bool,
    can_delete: bool,
    can_read_receipt: bool,
) -> i32 {
    if action == 0 {
        return DT_ROUTE_NONE;
    }
    if action < 0 || action == 1 {
        return if can_react_quick {
            DT_ROUTE_REACT
        } else {
            DT_ROUTE_NONE
        };
    }
    if action == 2 {
        return if can_open_menu {
            DT_ROUTE_MENU
        } else {
            DT_ROUTE_NONE
        };
    }
    if !has_ordinary_message {
        return DT_ROUTE_NONE;
    }
    match action {
        3 => if can_translate { DT_ROUTE_TRANSLATE } else { DT_ROUTE_NONE },
        4 => if can_reply { DT_ROUTE_REPLY } else { DT_ROUTE_NONE },
        5 => if can_save { DT_ROUTE_SAVE } else { DT_ROUTE_NONE },
        6 => if can_repost { DT_ROUTE_REPOST } else { DT_ROUTE_NONE },
        7 => if can_repeat_copy { DT_ROUTE_REPEAT_COPY } else { DT_ROUTE_NONE },
        8 => if can_edit {
            if is_todo { DT_ROUTE_EDIT_TODO } else { DT_ROUTE_EDIT }
        } else {
            DT_ROUTE_NONE
        },
        9 => if can_translate_ai { DT_ROUTE_AI_TRANSLATE } else { DT_ROUTE_NONE },
        10 => if can_delete { DT_ROUTE_DELETE } else { DT_ROUTE_NONE },
        11 => if can_read_receipt { DT_ROUTE_READ } else { DT_ROUTE_NONE },
        _ => DT_ROUTE_NONE,
    }
}

/// Computes packed iOS floating-bubble composer geometry (`left_margin | right_margin << 16 |
/// edit_right_min << 32 | side_visible << 48`), all clamped to `[0, 65535]`.
#[allow(clippy::too_many_arguments)]
pub fn compute_ios_input_geometry(
    enabled: bool,
    is_normal: bool,
    send_width: i32,
    default_height: i32,
    min_input_height: i32,
    left_inset: i32,
    extra_pad: i32,
    has_draft_translate: bool,
) -> i64 {
    let clamp16 = |v: i32| -> u64 { v.clamp(0, 65_535) as u64 };
    if !enabled {
        return 0;
    }
    let def_h = default_height.max(1);
    let min_h = min_input_height.max(1);
    let safe_send = send_width.max(def_h);
    let left_margin = if is_normal { left_inset.max(0) } else { 0 };
    let right_margin = if is_normal { def_h } else { min_h };
    let extra_send = (safe_send - (def_h + extra_pad.max(0))).max(0);
    let draft_translate_width = if has_draft_translate { def_h } else { 0 };
    let edit_right_min = base_edit_right_margin(def_h) + extra_send + draft_translate_width;
    let side_visible = u64::from(is_normal);
    (clamp16(left_margin)
        | (clamp16(right_margin) << 16)
        | (clamp16(edit_right_min) << 32)
        | (side_visible << 48)) as i64
}

#[inline]
const fn base_edit_right_margin(default_height: i32) -> i32 {
    default_height + 1
}

/// Decides whether `showOpenUrlAlert` should show a confirmation prompt before opening a link.
pub fn should_confirm_link(
    is_internal_url: bool,
    ask: bool,
    is_mailto: bool,
    must_not_confirm_native: bool,
    skip_ordinary: bool,
    confirm_all: bool,
) -> bool {
    if is_mailto {
        return false;
    }
    if must_not_confirm_native {
        return confirm_all;
    }
    if confirm_all {
        return true;
    }
    !(is_internal_url || !ask || skip_ordinary)
}

/// Decides whether `AndroidUtilities.shouldShowUrlInAlert` should force confirmation upfront.
pub fn should_show_url_in_alert(
    is_punycode: bool,
    is_mailto: bool,
    must_not_confirm_native: bool,
    skip_ordinary: bool,
    confirm_all: bool,
) -> bool {
    if is_mailto {
        return false;
    }
    if confirm_all {
        return true;
    }
    if skip_ordinary || must_not_confirm_native {
        return false;
    }
    is_punycode
}

/// FNV-1a 64-bit fingerprint over UTF-16 code units, length, and formatting salt (`extra`).
pub fn draft_fingerprint_utf16(units: &[u16], extra: i64) -> i64 {
    let mut hash: u64 = 0xcbf29ce484222325;
    let prime: u64 = 0x100000001b3;
    for byte in (units.len() as u64).to_le_bytes() {
        hash ^= u64::from(byte);
        hash = hash.wrapping_mul(prime);
    }
    for byte in (extra as u64).to_le_bytes() {
        hash ^= u64::from(byte);
        hash = hash.wrapping_mul(prime);
    }
    for &unit in units {
        hash ^= u64::from(unit & 0xFF);
        hash = hash.wrapping_mul(prime);
        hash ^= u64::from(unit >> 8);
        hash = hash.wrapping_mul(prime);
    }
    hash as i64
}

/// Guards async AI / translation draft replacement so late responses never overwrite edited text,
/// switched chats, or different active accounts/sessions.
#[inline]
#[allow(clippy::too_many_arguments)]
pub fn can_apply_draft_result(
    req_account: i32,
    req_dialog: i64,
    req_login: i32,
    req_revision: i64,
    req_snapshot_hash: i64,
    cur_account: i32,
    cur_dialog: i64,
    cur_login: i32,
    cur_revision: i64,
    cur_snapshot_hash: i64,
    is_active: bool,
) -> bool {
    is_active
        && req_account >= 0
        && req_account == cur_account
        && req_dialog != 0
        && req_dialog == cur_dialog
        && req_login > 0
        && req_login == cur_login
        && req_revision == cur_revision
        && req_snapshot_hash == cur_snapshot_hash
}

#[unsafe(no_mangle)]
pub extern "C" fn niagram_rust_should_send_silently(
    policy: i32,
    ghost_active_flags: i32,
) -> i32 {
    i32::from(should_send_silently(policy, ghost_active_flags))
}

#[unsafe(no_mangle)]
pub extern "C" fn niagram_rust_resolve_send_notify(
    policy: i32,
    ghost_active_flags: i32,
    manual_choice: i32,
    is_self_chat: i32,
    is_channel_silent_pref: i32,
) -> i32 {
    i32::from(resolve_send_notify(
        policy,
        ghost_active_flags,
        manual_choice,
        is_self_chat != 0,
        is_channel_silent_pref != 0,
    ))
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn niagram_rust_draft_fingerprint_utf16(
    input: *const u16,
    len: usize,
    extra: i64,
) -> i64 {
    if input.is_null() || len == 0 {
        return draft_fingerprint_utf16(&[], extra);
    }
    let units = unsafe { slice::from_raw_parts(input, len) };
    draft_fingerprint_utf16(units, extra)
}

#[unsafe(no_mangle)]
pub extern "C" fn niagram_rust_can_apply_draft_result(
    req_account: i32,
    req_dialog: i64,
    req_login: i32,
    req_revision: i64,
    req_snapshot_hash: i64,
    cur_account: i32,
    cur_dialog: i64,
    cur_login: i32,
    cur_revision: i64,
    cur_snapshot_hash: i64,
    is_active: i32,
) -> i32 {
    i32::from(can_apply_draft_result(
        req_account,
        req_dialog,
        req_login,
        req_revision,
        req_snapshot_hash,
        cur_account,
        cur_dialog,
        cur_login,
        cur_revision,
        cur_snapshot_hash,
        is_active != 0,
    ))
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "C" fn niagram_rust_resolve_double_tap_route(
    action: i32,
    has_ordinary_message: i32,
    can_react_quick: i32,
    can_open_menu: i32,
    can_translate: i32,
    can_translate_ai: i32,
    can_reply: i32,
    can_save: i32,
    can_repost: i32,
    can_repeat_copy: i32,
    can_edit: i32,
    is_todo: i32,
    can_delete: i32,
    can_read_receipt: i32,
) -> i32 {
    resolve_double_tap_route(
        action,
        has_ordinary_message != 0,
        can_react_quick != 0,
        can_open_menu != 0,
        can_translate != 0,
        can_translate_ai != 0,
        can_reply != 0,
        can_save != 0,
        can_repost != 0,
        can_repeat_copy != 0,
        can_edit != 0,
        is_todo != 0,
        can_delete != 0,
        can_read_receipt != 0,
    )
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "C" fn niagram_rust_compute_ios_input_geometry(
    enabled: i32,
    is_normal: i32,
    send_width: i32,
    default_height: i32,
    min_input_height: i32,
    left_inset: i32,
    extra_pad: i32,
    has_draft_translate: i32,
) -> i64 {
    compute_ios_input_geometry(
        enabled != 0,
        is_normal != 0,
        send_width,
        default_height,
        min_input_height,
        left_inset,
        extra_pad,
        has_draft_translate != 0,
    )
}

pub const ROUND_ID_FLAG_SHORT: u32 = 1 << 0;
pub const ROUND_ID_FLAG_REPEATING: u32 = 1 << 1;
pub const ROUND_ID_FLAG_TRAILING_ZEROS: u32 = 1 << 2;
pub const ROUND_ID_FLAG_SEQUENTIAL: u32 = 1 << 3;
pub const ROUND_ID_FLAG_PALINDROME: u32 = 1 << 4;
pub const ROUND_ID_FLAG_PATTERN: u32 = 1 << 5;

pub const EXPORT_FMT_CSV: i32 = 0;
pub const EXPORT_FMT_TXT: i32 = 1;
pub const EXPORT_FMT_JSON: i32 = 2;

/// Formats a positive `i64` into decimal ASCII digits in `buf`, returning its length (0 for `<= 0`).
fn format_positive_digits(user_id: i64, buf: &mut [u8; 20]) -> usize {
    if user_id <= 0 {
        return 0;
    }
    let mut n = user_id as u64;
    let mut len = 0usize;
    let mut rev = [0u8; 20];
    while n > 0 {
        rev[len] = b'0' + (n % 10) as u8;
        n /= 10;
        len += 1;
    }
    for i in 0..len {
        buf[i] = rev[len - 1 - i];
    }
    len
}

/// Classifies a Telegram numeric user ID into roundness flags, score (`0..=100`), and decimal digit count.
/// Packed as `flags | (score << 16) | (digits << 32)`. Returns `0` for non-positive IDs.
pub fn classify_round_id(user_id: i64) -> i64 {
    let mut buf = [0u8; 20];
    let len = format_positive_digits(user_id, &mut buf);
    if len == 0 {
        return 0;
    }
    let digits = &buf[..len];
    let mut flags = 0u32;
    let mut score = 0u32;

    if len <= 7 {
        flags |= ROUND_ID_FLAG_SHORT;
        score += (8 - len as u32) * 5;
    }

    let mut max_run = 1usize;
    let mut cur_run = 1usize;
    let mut max_asc = 1usize;
    let mut cur_asc = 1usize;
    let mut max_desc = 1usize;
    let mut cur_desc = 1usize;
    let mut distinct_mask = 1u16 << (digits[0] - b'0');
    for i in 1..len {
        let prev = digits[i - 1];
        let curr = digits[i];
        distinct_mask |= 1u16 << (curr - b'0');
        if curr == prev {
            cur_run += 1;
            if cur_run > max_run {
                max_run = cur_run;
            }
        } else {
            cur_run = 1;
        }
        if curr == prev + 1 {
            cur_asc += 1;
            if cur_asc > max_asc {
                max_asc = cur_asc;
            }
        } else {
            cur_asc = 1;
        }
        if prev == curr + 1 {
            cur_desc += 1;
            if cur_desc > max_desc {
                max_desc = cur_desc;
            }
        } else {
            cur_desc = 1;
        }
    }

    if len >= 2 && max_run == len {
        flags |= ROUND_ID_FLAG_REPEATING;
        score += 55;
    } else if max_run >= 3 {
        flags |= ROUND_ID_FLAG_REPEATING;
        score += (max_run as u32) * 7;
    }

    let trailing_zeros = digits.iter().rev().take_while(|&&d| d == b'0').count();
    if trailing_zeros >= 3 || (trailing_zeros == 2 && len <= 6) {
        flags |= ROUND_ID_FLAG_TRAILING_ZEROS;
        score += (trailing_zeros as u32) * 9;
    }

    let max_seq = max_asc.max(max_desc);
    if len >= 4 && max_seq == len {
        flags |= ROUND_ID_FLAG_SEQUENTIAL;
        score += 45;
    } else if max_seq >= 5 {
        flags |= ROUND_ID_FLAG_SEQUENTIAL;
        score += (max_seq as u32) * 6;
    }

    let is_palindrome = len >= 4 && (0..len / 2).all(|i| digits[i] == digits[len - 1 - i]);
    if is_palindrome {
        flags |= ROUND_ID_FLAG_PALINDROME;
        score += 38;
    }

    let is_periodic = len >= 4
        && (2..=len / 2).any(|p| len % p == 0 && (p..len).all(|i| digits[i] == digits[i - p]));
    let is_all_pairs = len >= 4
        && len % 2 == 0
        && (0..len).step_by(2).all(|i| digits[i] == digits[i + 1]);
    let is_two_distinct = len >= 5 && distinct_mask.count_ones() <= 2;
    if is_periodic || is_all_pairs || is_two_distinct {
        flags |= ROUND_ID_FLAG_PATTERN;
        score += if is_periodic {
            36
        } else if is_all_pairs {
            30
        } else {
            22
        };
    }

    let clamped_score = if flags != 0 { score.clamp(1, 100) } else { 0 };
    (flags as i64) | ((clamped_score as i64) << 16) | ((len as i64) << 32)
}

/// Orders contacts oldest-account-first (ascending positive numeric Telegram user ID; invalid `<= 0` last).
#[inline]
pub fn compare_contacts_by_id_age(id_a: i64, id_b: i64) -> i32 {
    match (id_a > 0, id_b > 0) {
        (true, false) => -1,
        (false, true) => 1,
        (false, false) => 0,
        (true, true) => id_a.cmp(&id_b) as i32,
    }
}

/// Orders round-ID contacts before non-round ones (by roundness score descending, then oldest ID ascending).
/// Returns `0` when both contacts are non-round so the caller preserves native name order.
pub fn compare_contacts_by_round_id(id_a: i64, id_b: i64) -> i32 {
    let pa = classify_round_id(id_a) as u64;
    let pb = classify_round_id(id_b) as u64;
    let ra = (pa & 0xFFFF) != 0;
    let rb = (pb & 0xFFFF) != 0;
    match (ra, rb) {
        (true, false) => -1,
        (false, true) => 1,
        (false, false) => 0,
        (true, true) => {
            let sa = (pa >> 16) & 0xFFFF;
            let sb = (pb >> 16) & 0xFFFF;
            if sa != sb {
                sb.cmp(&sa) as i32
            } else {
                compare_contacts_by_id_age(id_a, id_b)
            }
        }
    }
}

fn push_csv_field(out: &mut String, value: &str) {
    if value.contains([',', '"', '\r', '\n']) {
        out.push('"');
        for ch in value.chars() {
            if ch == '"' {
                out.push('"');
            }
            out.push(ch);
        }
        out.push('"');
    } else {
        out.push_str(value);
    }
}

fn push_clean_single_line(out: &mut String, value: &str) {
    for ch in value.chars() {
        if matches!(ch, '\r' | '\n' | '\t') {
            out.push(' ');
        } else {
            out.push(ch);
        }
    }
}

fn push_json_string(out: &mut String, value: &str) {
    out.push('"');
    for ch in value.chars() {
        match ch {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => {
                use std::fmt::Write;
                let _ = write!(out, "\\u{:04x}", c as u32);
            }
            c => out.push(c),
        }
    }
    out.push('"');
}

fn round_reason_tokens(flags: u32) -> Vec<&'static str> {
    let mut out = Vec::new();
    if flags & ROUND_ID_FLAG_REPEATING != 0 {
        out.push("repeating");
    }
    if flags & ROUND_ID_FLAG_TRAILING_ZEROS != 0 {
        out.push("trailing_zeros");
    }
    if flags & ROUND_ID_FLAG_SEQUENTIAL != 0 {
        out.push("sequential");
    }
    if flags & ROUND_ID_FLAG_PALINDROME != 0 {
        out.push("palindrome");
    }
    if flags & ROUND_ID_FLAG_PATTERN != 0 {
        out.push("pattern");
    }
    if flags & ROUND_ID_FLAG_SHORT != 0 {
        out.push("short");
    }
    out
}

/// Formats a single contact export row in CSV (`0`), TXT (`1`), or JSON object line (`2`).
#[allow(clippy::too_many_arguments)]
pub fn format_contact_export_row(
    format: i32,
    rank: i32,
    user_id: i64,
    full_name: &str,
    username: &str,
    phone: &str,
    is_premium: bool,
) -> String {
    let packed = classify_round_id(user_id) as u64;
    let flags = (packed & 0xFFFF) as u32;
    let score = ((packed >> 16) & 0xFFFF) as u32;
    let digits = ((packed >> 32) & 0xFFFF) as u32;
    let is_round = flags != 0;
    let reasons = round_reason_tokens(flags);
    let safe_rank = rank.max(0);
    let mut out = String::with_capacity(96);

    match format {
        EXPORT_FMT_TXT => {
            use std::fmt::Write;
            let _ = write!(out, "#{safe_rank} | ID: {user_id} ({digits}d)");
            if is_round {
                let _ = write!(out, " [ROUND {score}: {}]", reasons.join(","));
            }
            out.push_str(" | ");
            push_clean_single_line(&mut out, full_name);
            if !username.is_empty() {
                out.push_str(" | @");
                push_clean_single_line(&mut out, username);
            }
            if !phone.is_empty() {
                out.push_str(" | ");
                push_clean_single_line(&mut out, phone);
            }
            if is_premium {
                out.push_str(" | Premium");
            }
        }
        EXPORT_FMT_JSON => {
            use std::fmt::Write;
            let _ = write!(
                out,
                "{{\"rank\":{safe_rank},\"id\":{user_id},\"digits\":{digits},\"is_round\":{is_round},\"round_score\":{score},\"round_reasons\":["
            );
            for (i, r) in reasons.iter().enumerate() {
                if i > 0 {
                    out.push(',');
                }
                push_json_string(&mut out, r);
            }
            out.push_str("],\"name\":");
            push_json_string(&mut out, full_name);
            out.push_str(",\"username\":");
            push_json_string(&mut out, username);
            out.push_str(",\"phone\":");
            push_json_string(&mut out, phone);
            let _ = write!(out, ",\"is_premium\":{is_premium}}}");
        }
        _ => {
            use std::fmt::Write;
            let _ = write!(
                out,
                "{safe_rank},{user_id},{digits},{is_round},{score},"
            );
            push_csv_field(&mut out, &reasons.join("|"));
            out.push(',');
            push_csv_field(&mut out, full_name);
            out.push(',');
            push_csv_field(&mut out, username);
            out.push(',');
            push_csv_field(&mut out, phone);
            let _ = write!(out, ",{is_premium}");
        }
    }
    out
}

#[unsafe(no_mangle)]
pub extern "C" fn niagram_rust_classify_round_id(user_id: i64) -> i64 {
    classify_round_id(user_id)
}

#[unsafe(no_mangle)]
pub extern "C" fn niagram_rust_compare_contacts_by_id_age(id_a: i64, id_b: i64) -> i32 {
    compare_contacts_by_id_age(id_a, id_b)
}

#[unsafe(no_mangle)]
pub extern "C" fn niagram_rust_compare_contacts_by_round_id(id_a: i64, id_b: i64) -> i32 {
    compare_contacts_by_round_id(id_a, id_b)
}

unsafe fn decode_utf16_opt(input: *const u16, len: usize) -> String {
    if input.is_null() || len == 0 {
        return String::new();
    }
    let units = unsafe { slice::from_raw_parts(input, len) };
    char::decode_utf16(units.iter().copied())
        .map(|r| r.unwrap_or(char::REPLACEMENT_CHARACTER))
        .collect()
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub unsafe extern "C" fn niagram_rust_format_contact_export_row_utf16_alloc(
    format: i32,
    rank: i32,
    user_id: i64,
    name: *const u16,
    name_len: usize,
    username: *const u16,
    username_len: usize,
    phone: *const u16,
    phone_len: usize,
    is_premium: i32,
    out_len: *mut usize,
) -> *mut u16 {
    let full_name = unsafe { decode_utf16_opt(name, name_len) };
    let uname = unsafe { decode_utf16_opt(username, username_len) };
    let ph = unsafe { decode_utf16_opt(phone, phone_len) };
    let row = format_contact_export_row(
        format,
        rank,
        user_id,
        &full_name,
        &uname,
        &ph,
        is_premium != 0,
    );
    let out: Vec<u16> = row.encode_utf16().collect();
    alloc_boxed_u16(out, out_len)
}

#[unsafe(no_mangle)]
pub extern "C" fn niagram_rust_should_confirm_link(
    is_internal_url: i32,
    ask: i32,
    is_mailto: i32,
    must_not_confirm_native: i32,
    skip_ordinary: i32,
    confirm_all: i32,
) -> i32 {
    i32::from(should_confirm_link(
        is_internal_url != 0,
        ask != 0,
        is_mailto != 0,
        must_not_confirm_native != 0,
        skip_ordinary != 0,
        confirm_all != 0,
    ))
}

#[unsafe(no_mangle)]
pub extern "C" fn niagram_rust_should_show_url_in_alert(
    is_punycode: i32,
    is_mailto: i32,
    must_not_confirm_native: i32,
    skip_ordinary: i32,
    confirm_all: i32,
) -> i32 {
    i32::from(should_show_url_in_alert(
        is_punycode != 0,
        is_mailto != 0,
        must_not_confirm_native != 0,
        skip_ordinary != 0,
        confirm_all != 0,
    ))
}

/// Downsamples mono little-endian PCM16 audio to 16 kHz mono PCM16 LE.
/// Uses integer box-averaging for exact integer ratios (e.g. 32 kHz -> 2:1, 48 kHz -> 3:1)
/// and linear interpolation for arbitrary rates above 16 kHz.
pub fn downsample_pcm16_mono_to_16k(input: &[u8], sample_rate: i32) -> Vec<u8> {
    const TARGET_RATE: i32 = 16_000;
    let in_samples = input.len() / 2;
    if in_samples == 0 || sample_rate <= 0 {
        return Vec::new();
    }
    if sample_rate == TARGET_RATE {
        return input[..in_samples * 2].to_vec();
    }
    if sample_rate < TARGET_RATE {
        // Do not invent samples for unsupported low rates; pass through bounded PCM safely.
        return Vec::new();
    }
    if sample_rate % TARGET_RATE == 0 {
        let ratio = (sample_rate / TARGET_RATE) as usize;
        let out_samples = in_samples / ratio;
        let mut out = Vec::with_capacity(out_samples * 2);
        for i in 0..out_samples {
            let mut sum: i32 = 0;
            let base = i * ratio * 2;
            for j in 0..ratio {
                let off = base + j * 2;
                let s = i16::from_le_bytes([input[off], input[off + 1]]);
                sum += s as i32;
            }
            let avg = (sum / ratio as i32).clamp(i16::MIN as i32, i16::MAX as i32) as i16;
            out.extend_from_slice(&avg.to_le_bytes());
        }
        return out;
    }
    let out_samples = ((in_samples as u64 * TARGET_RATE as u64) / sample_rate as u64) as usize;
    if out_samples == 0 {
        return Vec::new();
    }
    let step = sample_rate as f64 / TARGET_RATE as f64;
    let mut out = Vec::with_capacity(out_samples * 2);
    for i in 0..out_samples {
        let pos = i as f64 * step;
        let idx = pos as usize;
        if idx + 1 >= in_samples {
            let off = (in_samples - 1) * 2;
            out.extend_from_slice(&[input[off], input[off + 1]]);
        } else {
            let frac = pos - idx as f64;
            let o0 = idx * 2;
            let o1 = (idx + 1) * 2;
            let s0 = i16::from_le_bytes([input[o0], input[o0 + 1]]) as f64;
            let s1 = i16::from_le_bytes([input[o1], input[o1 + 1]]) as f64;
            let interp = (s0 + (s1 - s0) * frac)
                .round()
                .clamp(i16::MIN as f64, i16::MAX as f64) as i16;
            out.extend_from_slice(&interp.to_le_bytes());
        }
    }
    out
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn niagram_rust_downsample_pcm16_to_16k_alloc(
    input: *const u8,
    len: usize,
    sample_rate: i32,
    out_len: *mut usize,
) -> *mut u8 {
    if out_len.is_null() {
        return ptr::null_mut();
    }
    unsafe { *out_len = 0 };
    if input.is_null() || len < 2 || sample_rate < 16_000 {
        return ptr::null_mut();
    }
    let slice_in = unsafe { slice::from_raw_parts(input, len) };
    let mut buf = downsample_pcm16_mono_to_16k(slice_in, sample_rate);
    if buf.is_empty() {
        return ptr::null_mut();
    }
    buf.shrink_to_fit();
    let result_len = buf.len();
    let result_ptr = buf.as_mut_ptr();
    unsafe { *out_len = result_len };
    mem::forget(buf);
    result_ptr
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn niagram_rust_free_u8(ptr_buf: *mut u8, len: usize) {
    if !ptr_buf.is_null() {
        unsafe {
            let _ = Vec::from_raw_parts(ptr_buf, len, len);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cleans_english_and_numbers() {
        assert_eq!(
            normalize_transcript("  Hello ,   world ! It costs 3.14 at 12:30.Next line  "),
            "Hello, world! It costs 3.14 at 12:30. Next line"
        );
    }

    #[test]
    fn localizes_persian_punctuation_and_preserves_paragraphs() {
        assert_eq!(
            normalize_transcript("سلام , خوبی ?\r\n\r\n\r\nعدد 1,200 و لینک https://example.com/a.b تمام ; خداحافظ !"),
            "سلام، خوبی؟\n\nعدد 1,200 و لینک https://example.com/a.b تمام؛ خداحافظ!"
        );
    }

    #[test]
    fn zalgo_masks_excess_marks_and_preserves_utf16_length() {
        let normal: Vec<u16> = "سلام 😀".encode_utf16().collect();
        assert_eq!(mask_zalgo_utf16(&normal), None);

        let zalgo_str = "a\u{0300}\u{0301}\u{0302}\u{0303}b";
        let zalgo_u16: Vec<u16> = zalgo_str.encode_utf16().collect();
        let masked = mask_zalgo_utf16(&zalgo_u16).expect("zalgo masked");
        assert_eq!(masked.len(), zalgo_u16.len());
        assert_eq!(String::from_utf16(&masked).unwrap(), "a\u{200B}\u{200B}\u{200B}\u{200B}b");

        let with_vs = "a\u{0300}\u{0301}\u{0302}\u{FE0F}b";
        let vs_u16: Vec<u16> = with_vs.encode_utf16().collect();
        let masked_vs = mask_zalgo_utf16(&vs_u16).expect("zalgo with variation selector");
        assert_eq!(String::from_utf16(&masked_vs).unwrap(), "a\u{200B}\u{200B}\u{200B}\u{FE0F}b");
    }

    #[test]
    fn silent_policy_enum_and_ghost_mask() {
        assert!(!should_send_silently(SILENT_POLICY_NEVER, 0));
        assert!(!should_send_silently(SILENT_POLICY_NEVER, 0x1F));
        assert!(should_send_silently(SILENT_POLICY_ALWAYS, 0));
        assert!(!should_send_silently(SILENT_POLICY_WHEN_GHOST_ACTIVE, 0));
        for bit in 0..5 {
            assert!(should_send_silently(SILENT_POLICY_WHEN_GHOST_ACTIVE, 1 << bit));
        }
        assert!(!should_send_silently(SILENT_POLICY_WHEN_GHOST_ACTIVE, 1 << 5));
        assert!(!should_send_silently(99, 0x1F));
        assert!(!should_send_silently(-1, 0x1F));
    }

    #[test]
    fn manual_sound_choice_overrides_default() {
        // Auto follows Ghost silent policy unless self chat.
        assert!(!resolve_send_notify(SILENT_POLICY_ALWAYS, 0, MANUAL_SOUND_AUTO, false, false));
        assert!(resolve_send_notify(SILENT_POLICY_ALWAYS, 0, MANUAL_SOUND_AUTO, true, false));
        assert!(!resolve_send_notify(SILENT_POLICY_WHEN_GHOST_ACTIVE, 0x04, MANUAL_SOUND_AUTO, false, false));
        assert!(resolve_send_notify(SILENT_POLICY_WHEN_GHOST_ACTIVE, 0, MANUAL_SOUND_AUTO, false, false));
        // Channel mute bell keeps channel quiet on auto send.
        assert!(!resolve_send_notify(SILENT_POLICY_NEVER, 0, MANUAL_SOUND_AUTO, false, true));

        // Explicit "Send with sound" MUST override policy, ghost active, and channel bell.
        assert!(resolve_send_notify(SILENT_POLICY_ALWAYS, 0x1F, MANUAL_SOUND_LOUD, false, true));
        assert!(resolve_send_notify(SILENT_POLICY_WHEN_GHOST_ACTIVE, 0x01, MANUAL_SOUND_LOUD, false, false));

        // Explicit "Send without sound" MUST mute even when policy is Never or in self chat.
        assert!(!resolve_send_notify(SILENT_POLICY_NEVER, 0, MANUAL_SOUND_SILENT, true, false));
        assert!(!resolve_send_notify(SILENT_POLICY_NEVER, 0, MANUAL_SOUND_SILENT, false, false));
    }

    #[test]
    fn draft_apply_guard_and_utf16_fingerprint() {
        let fa_a: Vec<u16> = "سلام 🌍 **تست**".encode_utf16().collect();
        let fa_b: Vec<u16> = "سلام 🌍 **تست ویرایش‌شده**".encode_utf16().collect();
        let h_a_0 = draft_fingerprint_utf16(&fa_a, 0);
        let h_a_1 = draft_fingerprint_utf16(&fa_a, 1);
        let h_b_0 = draft_fingerprint_utf16(&fa_b, 0);
        assert_ne!(h_a_0, h_a_1);
        assert_ne!(h_a_0, h_b_0);

        assert!(can_apply_draft_result(0, -100123, 55, 12, h_a_1, 0, -100123, 55, 12, h_a_1, true));
        assert!(!can_apply_draft_result(0, -100123, 55, 12, h_a_1, 1, -100123, 55, 12, h_a_1, true));
        assert!(!can_apply_draft_result(0, -100123, 55, 12, h_a_1, 0, -100999, 55, 12, h_a_1, true));
        assert!(!can_apply_draft_result(0, -100123, 55, 12, h_a_1, 0, -100123, 56, 12, h_a_1, true));
        assert!(!can_apply_draft_result(0, -100123, 55, 12, h_a_1, 0, -100123, 55, 13, h_a_1, true));
        assert!(!can_apply_draft_result(0, -100123, 55, 12, h_a_1, 0, -100123, 55, 12, h_b_0, true));
        assert!(!can_apply_draft_result(0, -100123, 55, 12, h_a_1, 0, -100123, 55, 12, h_a_1, false));
        assert!(!can_apply_draft_result(0, 0, 55, 12, h_a_1, 0, 0, 55, 12, h_a_1, true));
    }

    #[test]
    fn double_tap_routes_and_eligibility() {
        assert_eq!(
            resolve_double_tap_route(0, true, true, true, true, true, true, true, true, true, true, false, true, true),
            DT_ROUTE_NONE
        );
        assert_eq!(
            resolve_double_tap_route(-1, false, true, false, false, false, false, false, false, false, false, false, false, false),
            DT_ROUTE_REACT
        );
        assert_eq!(
            resolve_double_tap_route(2, false, false, true, false, false, false, false, false, false, false, false, false, false),
            DT_ROUTE_MENU
        );
        // Edit on non-editable message must reject so single-tap isn't delayed, while ToDo routes separately.
        assert_eq!(
            resolve_double_tap_route(8, true, true, true, false, false, false, false, false, false, false, false, false, false),
            DT_ROUTE_NONE
        );
        assert_eq!(
            resolve_double_tap_route(8, true, true, true, false, false, false, false, false, false, true, false, false, false),
            DT_ROUTE_EDIT
        );
        assert_eq!(
            resolve_double_tap_route(8, true, true, true, false, false, false, false, false, false, true, true, false, false),
            DT_ROUTE_EDIT_TODO
        );
        // Repeat-copy and AI translate require their respective guards.
        assert_eq!(
            resolve_double_tap_route(9, true, true, true, true, false, true, true, true, true, true, false, true, true),
            DT_ROUTE_NONE
        );
        assert_eq!(
            resolve_double_tap_route(9, true, true, true, true, true, true, true, true, true, true, false, true, true),
            DT_ROUTE_AI_TRANSLATE
        );
        assert_eq!(
            resolve_double_tap_route(7, false, true, true, true, true, true, true, true, true, true, false, true, true),
            DT_ROUTE_NONE
        );
        assert_eq!(
            resolve_double_tap_route(7, true, true, true, true, true, true, true, true, true, true, false, true, true),
            DT_ROUTE_REPEAT_COPY
        );
    }

    #[test]
    fn ios_input_geometry_transitions() {
        assert_eq!(compute_ios_input_geometry(false, true, 144, 144, 132, 45, 36, false), 0);
        let normal = compute_ios_input_geometry(true, true, 200, 144, 144, 45, 36, true) as u64;
        assert_eq!(normal & 0xFFFF, 45);
        assert_eq!((normal >> 16) & 0xFFFF, 144);
        assert_eq!((normal >> 32) & 0xFFFF, 145 + (200 - 180) + 144);
        assert_eq!((normal >> 48) & 1, 1);

        let editing = compute_ios_input_geometry(true, false, 144, 144, 132, 45, 36, false) as u64;
        assert_eq!(editing & 0xFFFF, 0);
        assert_eq!((editing >> 16) & 0xFFFF, 132);
        assert_eq!((editing >> 48) & 1, 0);
    }

    #[test]
    fn link_confirmation_policy_cases() {
        // Mailto never prompts.
        assert!(!should_confirm_link(false, true, true, false, false, true));
        assert!(!should_show_url_in_alert(true, true, false, false, true));

        // Ordinary external link respects ask / skip / confirm_all.
        assert!(should_confirm_link(false, true, false, false, false, false));
        assert!(!should_confirm_link(false, true, false, false, true, false));
        assert!(should_confirm_link(false, true, false, false, true, true));

        // Inline links & trusted telegraph override when confirm_all is explicitly on.
        assert!(!should_confirm_link(true, false, false, true, false, false));
        assert!(should_confirm_link(true, false, false, true, false, true));
        assert!(!should_show_url_in_alert(false, false, false, false, false));
        assert!(should_show_url_in_alert(false, false, false, false, true));
        assert!(should_show_url_in_alert(true, false, false, false, false));
        assert!(!should_show_url_in_alert(true, false, false, true, false));
    }

    #[test]
    fn round_id_classification_all_rules() {
        assert_eq!(classify_round_id(0), 0);
        assert_eq!(classify_round_id(-42), 0);

        let flags = |id| (classify_round_id(id) as u64 & 0xFFFF) as u32;
        let score = |id| ((classify_round_id(id) as u64 >> 16) & 0xFFFF) as u32;
        let digits = |id| ((classify_round_id(id) as u64 >> 32) & 0xFFFF) as u32;

        // Repeating all-same + short + palindrome
        assert_eq!(digits(777_777), 6);
        assert_ne!(flags(777_777) & ROUND_ID_FLAG_REPEATING, 0);
        assert_ne!(flags(777_777) & ROUND_ID_FLAG_SHORT, 0);
        assert_ne!(flags(777_777) & ROUND_ID_FLAG_PALINDROME, 0);
        assert_eq!(score(777_777), 100);

        // Run of 3+ identical digits in a longer ID
        assert_ne!(flags(1_238_888_123) & ROUND_ID_FLAG_REPEATING, 0);

        // Trailing zeros
        assert_ne!(flags(1_500_000) & ROUND_ID_FLAG_TRAILING_ZEROS, 0);
        assert_ne!(flags(123_400) & ROUND_ID_FLAG_TRAILING_ZEROS, 0);
        assert_eq!(flags(1_234_567_800) & ROUND_ID_FLAG_TRAILING_ZEROS, 0);

        // Sequential ascending & descending
        assert_ne!(flags(123_456) & ROUND_ID_FLAG_SEQUENTIAL, 0);
        assert_ne!(flags(9_876_543) & ROUND_ID_FLAG_SEQUENTIAL, 0);
        assert_ne!(flags(1_234_567_890) & ROUND_ID_FLAG_SEQUENTIAL, 0);

        // Palindrome
        assert_ne!(flags(123_44_321) & ROUND_ID_FLAG_PALINDROME, 0);
        assert_ne!(flags(123_454_321) & ROUND_ID_FLAG_PALINDROME, 0);

        // Repeating pattern / pairs / two distinct digits
        assert_ne!(flags(12_121_212) & ROUND_ID_FLAG_PATTERN, 0);
        assert_ne!(flags(11_223_344) & ROUND_ID_FLAG_PATTERN, 0);
        assert_ne!(flags(10_101_101) & ROUND_ID_FLAG_PATTERN, 0);

        // Short ID alone
        assert_eq!(flags(8_472_913), ROUND_ID_FLAG_SHORT);
        assert_eq!(digits(8_472_913), 7);

        // Ordinary long IDs are NOT round
        assert_eq!(classify_round_id(1_847_293_654) & 0xFFFF, 0);
        assert_eq!((classify_round_id(1_847_293_654) as u64 >> 32) & 0xFFFF, 10);
        assert_eq!(classify_round_id(592_837_461) & 0xFFFF, 0);
    }

    #[test]
    fn contacts_id_age_and_round_comparators() {
        assert_eq!(compare_contacts_by_id_age(100, 200), -1);
        assert_eq!(compare_contacts_by_id_age(200, 100), 1);
        assert_eq!(compare_contacts_by_id_age(100, 100), 0);
        assert_eq!(compare_contacts_by_id_age(100, 0), -1);
        assert_eq!(compare_contacts_by_id_age(0, 100), 1);
        assert_eq!(compare_contacts_by_id_age(-5, 0), 0);

        // Round always beats non-round; higher score beats lower; ties break by older ID.
        assert_eq!(compare_contacts_by_round_id(777_777, 1_847_293_654), -1);
        assert_eq!(compare_contacts_by_round_id(1_847_293_654, 777_777), 1);
        assert_eq!(compare_contacts_by_round_id(777_777, 8_472_913), -1);
        assert_eq!(compare_contacts_by_round_id(111_111, 222_222), -1);
        assert_eq!(compare_contacts_by_round_id(1_847_293_654, 1_592_837_461), 0);
    }

    #[test]
    fn contact_export_row_formats() {
        let csv = format_contact_export_row(
            EXPORT_FMT_CSV,
            1,
            777_777,
            "علی, \"تست\"\nدوم",
            "ali_test",
            "+12025550123",
            true,
        );
        assert!(csv.starts_with("1,777777,6,true,100,"));
        assert!(csv.contains("\"علی, \"\"تست\"\"\nدوم\""));
        assert!(csv.ends_with(",ali_test,+12025550123,true"));

        let txt = format_contact_export_row(
            EXPORT_FMT_TXT,
            2,
            1_847_293_654,
            "سارا\nرضایی",
            "",
            "",
            false,
        );
        assert_eq!(txt, "#2 | ID: 1847293654 (10d) | سارا رضایی");

        let json = format_contact_export_row(
            EXPORT_FMT_JSON,
            3,
            123_456,
            "Test \"\\ \u{0001}",
            "u",
            "+123",
            true,
        );
        assert!(json.starts_with("{\"rank\":3,\"id\":123456,\"digits\":6,\"is_round\":true,"));
        assert!(json.contains("\"name\":\"Test \\\"\\\\ \\u0001\""));
        assert!(json.ends_with(",\"is_premium\":true}"));
    }

    #[test]
    fn pcm16_downsample_16k_32k_48k() {
        // 16 kHz passthrough (drops trailing odd byte safely)
        let pcm16 = [0x01u8, 0x00, 0xFF, 0x7F, 0xAA];
        assert_eq!(downsample_pcm16_mono_to_16k(&pcm16, 16_000), vec![0x01, 0x00, 0xFF, 0x7F]);

        // 48 kHz -> 16 kHz (3:1 integer average, including signed negatives)
        let mut pcm48 = Vec::new();
        for s in [300i16, 600, 900, -300, -600, -900] {
            pcm48.extend_from_slice(&s.to_le_bytes());
        }
        let out48 = downsample_pcm16_mono_to_16k(&pcm48, 48_000);
        assert_eq!(out48.len(), 4);
        assert_eq!(i16::from_le_bytes([out48[0], out48[1]]), 600);
        assert_eq!(i16::from_le_bytes([out48[2], out48[3]]), -600);

        // 32 kHz -> 16 kHz (2:1 integer average)
        let mut pcm32 = Vec::new();
        for s in [1000i16, 2000, 4000, 0] {
            pcm32.extend_from_slice(&s.to_le_bytes());
        }
        let out32 = downsample_pcm16_mono_to_16k(&pcm32, 32_000);
        assert_eq!(out32.len(), 4);
        assert_eq!(i16::from_le_bytes([out32[0], out32[1]]), 1500);
        assert_eq!(i16::from_le_bytes([out32[2], out32[3]]), 2000);

        // Unsupported low rate or empty input
        assert!(downsample_pcm16_mono_to_16k(&pcm16, 8_000).is_empty());
        assert!(downsample_pcm16_mono_to_16k(&[], 48_000).is_empty());
    }
}
