#!/usr/bin/env bash
# Invariant self-check for 帅哥悬浮助手. Every fixed bug becomes a check here.
# Usage: ./selfcheck.sh   (exit 0 = all invariants hold at code level)
set -u
cd "$(dirname "$0")"
SRC="src/com/shuaige/floating"
FAIL=0
pass(){ echo "PASS  $1"; }
fail(){ echo "FAIL  $1"; FAIL=1; }
has(){ grep -q "$1" $SRC/*.java; }
hasnt(){ ! grep -qi "$1" $SRC/*.java AndroidManifest.xml; }

# I1 Pill tap always expands + v2.8 mini pill in status-bar row
# (user device screenshot: v2.7 168x48 flush-top pill "好大啊 好不适配",
# wants his 2nd photo = system 流体云 mini pill, ~28% width, one row).
# Touch: v1.8/v1.9 SystemUI intercepts taps in status-bar zone (~32dp),
# so window stays 64dp tall: visual 32 at top gap 4 + 28 transparent
# extension, y=32..64 below interception zone receives tap/long-press.
has "PILL_Y_DP = 0" && has "PILL_VISUAL_TOP_DP = 4" \
  && pass "I1 v2.8 mini pill in status-bar row (y=0, visualTop=4)" || fail "I1 pill not in status row"
has "PILL_WINDOW_W_DP = 112" && has "PILL_WINDOW_H_DP = 64" \
  && pass "I1 pill touch window 112x64dp (taller than visual)" || fail "I1 pill touch window wrong"
[ "$(grep -c 'setOnClickListener' $SRC/OverlayService.java)" -ge 2 ] \
  && grep -q "container.setOnClickListener" $SRC/OverlayService.java \
  && grep -q "header.setOnClickListener" $SRC/OverlayService.java \
  && pass "I1 plain click listeners on container+header" || fail "I1 click listeners missing"
has "setOnLongClickListener" && pass "I1 long-press voice listener exists" || fail "I1 long-press missing"
hasnt "PillTouch" && pass "I1 custom PillTouch tap logic removed (less code)" || fail "I1 PillTouch still present"
hasnt "FLAG_NOT_TOUCHABLE" && pass "I1 no FLAG_NOT_TOUCHABLE anywhere" || fail "I1 FLAG_NOT_TOUCHABLE present"
has "FLAG_LAYOUT_NO_LIMITS" && has "LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES" \
  && pass "I1 NO_LIMITS+cutout mode: window reaches true top edge" || fail "I1 top-edge flags missing"
grep -q "restartOverlay" $SRC/MainActivity.java \
  && pass "I1 start path stops old overlay before fresh start" || fail "I1 stale overlay can survive restart"

# I2 Back never swallowed by pill
has "FLAG_NOT_FOCUSABLE" && pass "I2 pill window NOT_FOCUSABLE (BACK passes through)" || fail "I2 NOT_FOCUSABLE missing"
has "FLAG_NOT_TOUCH_MODAL" && pass "I2 NOT_TOUCH_MODAL set" || fail "I2 NOT_TOUCH_MODAL missing"

# I3 Sensitive app always hides + stops capture
grep -q "enterBlocked" $SRC/OverlayService.java && grep -q "wm.removeView(container)" $SRC/OverlayService.java \
  && grep -q "stopCapture()" $SRC/OverlayService.java \
  && pass "I3 blocked app removes window + stops capture" || fail "I3 blocked handling incomplete"

# I4 Frame sent only on ask (single DeepSeek call path from submitQuestion)
CALLS=$(grep -c "DeepSeekClient.ask" $SRC/OverlayService.java)
[ "$CALLS" = "1" ] && pass "I4 exactly one DeepSeek call site (on ask)" || fail "I4 DeepSeek call sites=$CALLS"

# I5 Answer card always auto/manual shrinkable
has "autoDismiss" && has "dismissAnswer" \
  && pass "I5 auto-dismiss + manual dismiss exist" || fail "I5 dismiss paths missing"

# I6 Phase-2 control exists ONLY behind default-off switch + confirm
# card (user approved 2026-12-22, "先别着急操作"). No Shizuku/root.
! grep -rqi "rikka\|shizuku.api" $SRC && grep -q "controlOn" $SRC/Prefs.java \
  && grep -q "getBoolean(KEY_CONTROL, false)" $SRC/Prefs.java \
  && pass "I6 control default OFF, no Shizuku" || fail "I6 control not default-off"

# I7 Host-only + permissions frozen
HOSTS=$(grep -rhoE "https?://[A-Za-z0-9.-]+" $SRC | sort -u)
[ "$HOSTS" = "https://api.deepseek.com
https://raw.githubusercontent.com" ] && pass "I7 hosts deepseek + github raw update only" || fail "I7 hosts: $HOSTS"
PERMS=$(grep -o 'android\.permission\.[A-Z_]*' AndroidManifest.xml | sort -u | tr '\n' ' ')
EXPECTED="android.permission.BIND_ACCESSIBILITY_SERVICE android.permission.FOREGROUND_SERVICE android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION android.permission.INTERNET android.permission.PACKAGE_USAGE_STATS android.permission.POST_NOTIFICATIONS android.permission.RECORD_AUDIO android.permission.REQUEST_INSTALL_PACKAGES android.permission.SYSTEM_ALERT_WINDOW "
[ "$PERMS" = "$EXPECTED" ] && pass "I7 permission set unchanged" || fail "I7 permissions: $PERMS"

# I8 v2.0 contracted pill: typing bar above keyboard, cloud reply card.
# User photos 2026-12-21: expanded top card occluded screen while typing.
has "showInputBar" && has "Gravity.BOTTOM" \
  && pass "I8 tap pill -> keyboard + slim bar above it (Gravity.BOTTOM)" || fail "I8 input bar missing"
hasnt "Mode.INPUT" && hasnt "Mode.ANSWER" \
  && pass "I8 no top expanded input/answer card modes (pill stays contracted)" || fail "I8 old top-card modes remain"
has "CloudBg" && has "BUBBLE_ZONE_DP" && has "applyCardP" \
  && pass "I8 cloud bubbles connect pill to reply card" || fail "I8 cloud card missing"
grep -q "hideInputBar(true)" $SRC/OverlayService.java && grep -q "hideCardInstant()" $SRC/OverlayService.java \
  && grep -q "hideQuestionBubble()" $SRC/OverlayService.java \
  && pass "I8 blocked/destroy hides bar+card+bubble windows" || fail "I8 extra windows may survive hide"
has "onPillTap" && grep -q "if (cardShown) { dismissAnswer" $SRC/OverlayService.java \
  && pass "I8 tap pill dismisses reply card manually" || fail "I8 pill-tap dismiss missing"

# I9/I13 v2.6 REAL animated character (bug: static PNG + transform
# wiggle looked 死板/僵硬）. Sprite sheets from 帅哥's own avatar
# videos, 24fps frame playback + inter-frame blend (v2.6 silky, bug:
# 12fps not smooth enough; working gray desk edge cropped/keyed),
# state-mapped, pauses hidden/screen-off.
has "SpriteAvatar" && has "sprite_idle" && has "sprite_working" \
  && has "sprite_waking" && has "sprite_making" && has "sprite_milestone" \
  && pass "I13 five real-animation sprite sheets wired" || fail "I13 sprite sheets missing"
for f in idle working waking making milestone; do
  [ -f res/drawable-nodpi/sprite_$f.png ] || { echo "FAIL  I13 sprite_$f.png missing"; FAIL=1; }
done
[ $FAIL = 0 ] && pass "I13 sprite assets present in APK resources"
grep -q "24 / 1000" $SRC/OverlayService.java && grep -q "% 120" $SRC/OverlayService.java \
  && grep -q "FPS = 24" make_sprites.py \
  && pass "I13 24fps sprites + blend playback (v2.6 silky)" || fail "I13 not 24fps"
has "avatarCelebrate" && has "SpriteAvatar.WAKING" && has "SpriteAvatar.WORKING" \
  && pass "I13 state mapping: tap=waking think/listen=working reply=milestone" || fail "I13 state mapping missing"
hasnt "nextBlinkAt" && pass "I13 fake blink-squash removed (real frames blink)" || fail "I13 stiff transform code remains"
grep -q "ACTION_SCREEN_OFF" $SRC/OverlayService.java \
  && grep -q "stopAnimations" $SRC/OverlayService.java \
  && pass "I9 sprite playback pauses on screen-off/blocked" || fail "I9 pause missing"
[ -f make_sprites.py ] && pass "I13 sprite generation script kept (reproducible)" || fail "I13 make_sprites.py missing"

# I11 v2.3 full-body立体形象 (bug: flat/rough cropped-face avatar).
# Less code/assets: ONE full-body asset, no circle crop/crossfade/avatar2.
[ -f res/drawable-nodpi/avatar_full.png ] && [ ! -e res/drawable-nodpi/avatar_idle.png ] \
  && [ ! -e res/drawable-nodpi/avatar_work.png ] && [ ! -e res/drawable-nodpi/avatar_orb.png ] \
  && pass "I11 single full-body asset, old face assets removed from APK" || fail "I11 old avatar assets remain"
hasnt "circleAvatar" && hasnt "crossfadeAvatar" && hasnt "avatar2" && hasnt "CENTER_CROP" \
  && pass "I11 no circle-crop/crossfade/second-avatar code paths" || fail "I11 flat-avatar code remains"
has "avatar_full" && has "FIT_CENTER" && has "AVATAR_H_DP = 40" \
  && pass "I11 full-body FIT_CENTER at 40dp, not cropped" || fail "I11 full-body avatar missing"
has "contactShadow" \
  && pass "I11 contact shadow under feet" || fail "I11 contact shadow missing"

# I12 v2.4 aesthetic integration (bug: character protruding above pill
# looked 突兀/怪). Avatar NEVER outside pill silhouette: v2.8 visual
# pill 112x32dp at top gap 4 in 64dp window, 26dp character inside
# with 3dp clearance top+bottom (applyBounds centers it), clip ON.
has "PILL_VISUAL_TOP_DP = 4" && has "PILL_VISUAL_H_DP = 32" \
  && has "PILL_AVATAR_H_DP = 26" \
  && pass "I12 visual pill 32dp, 26dp character inside, 3dp clearance" || fail "I12 pill geometry regressed"
hasnt "setClipChildren(false)" && hasnt "setClipToPadding(false)" \
  && pass "I12 clipping on: avatar cannot escape pill silhouette" || fail "I12 clip disabled (protrusion possible)"
grep -q "dp(34), dp(AVATAR_H_DP)" $SRC/OverlayService.java \
  && pass "I12 expanded-panel avatar 34x40dp unchanged" || fail "I12 avatar size regressed"
grep -q "avatar_full" AndroidManifest.xml && grep -q "avatar_full" $SRC/MainActivity.java \
  && pass "I11 icon + settings use same full-body character" || fail "I11 icon/settings avatar stale"

# I14 v2.7 clear chat history (user: button at expanded panel top-right).
# Two-step in-place confirm, clears ONLY displayed bubbles + model
# context history; settings/API key/blocklist/TTS prefs untouched;
# button absent from contracted pill (never intercepts pill tap).
has "clearChip" && has "确认清空" && has "clearChatHistory" \
  && pass "I14 clear button + two-step confirm exist" || fail "I14 clear button missing"
CLEAR_BODY=$(sed -n '/private void clearChatHistory/,/^    }/p' $SRC/OverlayService.java)
echo "$CLEAR_BODY" | grep -q "history.clear()" \
  && echo "$CLEAR_BODY" | grep -q "saveHistory()" \
  && echo "$CLEAR_BODY" | grep -q "historyList.removeAllViews()" \
  && pass "I14 clear wipes display + context history (memory+saved)" || fail "I14 clear incomplete"
echo "$CLEAR_BODY" | grep -qi "Prefs\|api_key\|blocklist\|tts" \
  && fail "I14 clear touches settings/key" \
  || pass "I14 clear does not touch settings/API key/blocklist/TTS"
grep -q "clearChip.setVisibility(pill ? View.GONE" $SRC/OverlayService.java \
  && grep -q "targetMode != Mode.HISTORY) return" $SRC/OverlayService.java \
  && pass "I14 clear button only in expanded panel, not contracted pill" || fail "I14 clear button may intercept pill tap"

# I15 v2.8 mini-pill size (bug: v2.7 pill too big/unadapted on device).
# Visual <=120x32dp, top gap small (status row, not flush, not below),
# touch window taller than visual+gap so tap survives status-bar zone.
PW=$(sed -n 's/.*PILL_VISUAL_W_DP = \([0-9]*\).*/\1/p' $SRC/OverlayService.java)
PH=$(sed -n 's/.*PILL_VISUAL_H_DP = \([0-9]*\).*/\1/p' $SRC/OverlayService.java)
PT=$(sed -n 's/.*PILL_VISUAL_TOP_DP = \([0-9]*\).*/\1/p' $SRC/OverlayService.java)
TW=$(sed -n 's/.*PILL_WINDOW_W_DP = \([0-9]*\).*/\1/p' $SRC/OverlayService.java)
TH=$(sed -n 's/.*PILL_WINDOW_H_DP = \([0-9]*\).*/\1/p' $SRC/OverlayService.java)
[ "$PW" -le 120 ] && [ "$PH" -le 32 ] && [ "$PH" -ge 28 ] \
  && pass "I15 visual pill ${PW}x${PH}dp within 流体云 size cap" || fail "I15 visual pill too big ${PW}x${PH}"
[ "$PT" -ge 2 ] && [ "$PT" -le 8 ] && [ $((PT + PH)) -le 38 ] \
  && pass "I15 top gap ${PT}dp, pill bottom $((PT + PH))dp = status row" || fail "I15 pill row position off"
[ "$TH" -ge 64 ] && [ "$TH" -gt $((PT + PH)) ] && [ "$TW" -ge "$PW" ] \
  && pass "I15 touch window ${TW}x${TH}dp extends below visual pill" || fail "I15 touch window too small"
has "pillLabel.setTextSize(13)" && grep -q "dp(24), dp(16)" $SRC/OverlayService.java \
  && pass "I15 label 13sp + wave 24x16dp scaled to mini pill" || fail "I15 pill contents not scaled"

# I16 v2.9 typing visibility (bug: user 打字看不到输入内容 — bar sat
# at y=0 behind keyboard when ColorOS dispatched no IME insets to the
# overlay, and ADJUST_RESIZE fought manual positioning).
# Invariant: bar bottom above keyboard top, typed text readable.
has "barAnchorY" && grep -q "barParams.y = barAnchorY()" $SRC/OverlayService.java \
  && pass "I16 bar at fixed anchor above keyboard (v3.3, see I19)" || fail "I16 bar not anchored"
grep -q "SOFT_INPUT_ADJUST_NOTHING" $SRC/OverlayService.java \
  && pass "I16 ADJUST_NOTHING: manual bar positioning, no resize fight" || fail "I16 softInputMode fights positioning"
grep -q "barInput.setTextColor(TEXT_MAIN)" $SRC/OverlayService.java \
  && grep -q "barInput.setTextSize(16)" $SRC/OverlayService.java \
  && grep -q "barInput.setMinHeight(dp(BAR_H_DP))" $SRC/OverlayService.java \
  && pass "I16 typed text white 16sp, field = BAR_H_DP (readable, unclipped)" || fail "I16 input text may be invisible/clipped"

# I17 v3.1 slim oval ONLY (v3.0 bug: bar too big/遮眼; user then
# clarified 只加一个聊天框，其他保持不变 — no settings/menu above or
# inside the oval). Invariant: single 44dp oval (text+mic+send),
# 12dp margins, 6dp IME gap, NO menu/chips in typing state at all.
has "BAR_H_DP = 44" \
  && grep -q "screenW() - dp(24)" $SRC/OverlayService.java \
  && grep -q "barParams.x = dp(12)" $SRC/OverlayService.java \
  && pass "I17 slim oval 44dp, 12dp margins, fixed anchor (I19)" || fail "I17 oval geometry wrong"
hasnt "barMenu" && hasnt "barCaptureChip" && hasnt "barTtsChip" \
  && pass "I17 no menu/chips above oval (dead menu code deleted)" || fail "I17 menu code remains"
! grep -q "···" $SRC/OverlayService.java \
  && grep -q "oval.addView(barInput" $SRC/OverlayService.java \
  && grep -q "oval.addView(mic" $SRC/OverlayService.java \
  && grep -q "oval.addView(send" $SRC/OverlayService.java \
  && pass "I17 oval = text + mic + send only, no more button" || fail "I17 oval has extra buttons"
grep -q "rounded(GLASS, dp(19))" $SRC/OverlayService.java \
  && grep -q "GLASS = 0xF2262830" $SRC/OverlayService.java \
  && grep -q "SEND_BLUE = 0xFF5AAAFF" $SRC/OverlayService.java \
  && grep -q 'roundBtn("🎤", 0x00000000)' $SRC/OverlayService.java \
  && pass "I17 design C fluid-cloud: charcoal, 19dp radius, blue send, plain mic" || fail "I17 design C style missing"

# I18 v3.2 stability (bug: user 闪了一下就没了 — pill/oval flashed
# then vanished). Root causes fixed: IME insets flicker hid the bar;
# stale blocklist FG event hid pill and fg==null never restored it;
# restart tore down + re-added pill; uncaught addView could crash.
has "safeAdd" && has "safeRemove" && has "safeUpdate" \
  && pass "I18 all window ops exception-safe + self-healing" || fail "I18 unsafe window ops remain"
[ "$(grep -c 'wm.addView' $SRC/OverlayService.java)" = "2" ] \
  && pass "I18 raw addView only inside safeAdd" || fail "I18 raw addView outside safeAdd"
! grep -q "hideInputBar(false)" $SRC/OverlayService.java \
  && pass "I18 insets/restart never hide the bar" || fail "I18 bar can be hidden by insets"
has "MOVE_TO_BACKGROUND" && has "isImePackage" \
  && grep -q "else if (!blocked && blockedNow) exitBlocked" $SRC/OverlayService.java \
  && pass "I18 true-foreground tracking, pill always restored" || fail "I18 blocklist can strand pill hidden"
has "ensurePillAttached" && has "barWatchdog" \
  && pass "I18 pill/bar watchdogs re-attach detached windows" || fail "I18 no watchdog"
has "barAnchorY" \
  && pass "I18 bar y fixed-anchored onscreen (no inset can move it)" || fail "I18 bar y movable"

# I19 v3.3 fixed anchor, insets NEVER trusted (user screenshots
# 2026-12-22 15:24: oval at bottom over dock, then fully behind the
# raised keyboard, pill 打字中). ColorOS gives the overlay no usable
# IME insets / animated intermediates drag it to y~0. Oval bottom
# margin = 41% of screen height; keyboard top ~39% from bottom.
hasnt "OnApplyWindowInsets" && hasnt "positionBarAboveIme" \
  && hasnt "fallbackImeHeight" && hasnt "imeHeightPx" \
  && pass "I19 IME insets positioning code deleted entirely" || fail "I19 insets positioning remains"
grep -q "BAR_BOTTOM_FRACTION = 0.41f" $SRC/OverlayService.java \
  && grep -q "heightPixels" $SRC/OverlayService.java \
  && pass "I19 fixed anchor: bottom margin = 41% screen height" || fail "I19 anchor fraction wrong"
# Coordinate math: ovalBottom(from top)=H-0.41H=0.59H <= 0.59H cap and
# above keyboard top 0.61H; ovalTop=0.59H-44dp>=0. Density 2.75 worst.
python3 - <<'PYEOF'
import sys
for H in (2400, 1600):
    y = round(H * 0.41)            # bottom margin px (Gravity.BOTTOM)
    bottom = H - y                 # oval bottom from top
    top = bottom - round(44 * 2.75)
    kb_top = round(H * 0.61)       # screenshot keyboard top
    ok = bottom <= H * 0.59 + 1 and bottom < kb_top and top >= 0
    print(f"I19 math H={H}: oval {top}..{bottom}px, keyboard top {kb_top}px, gap {kb_top-bottom}px -> {'OK' if ok else 'BAD'}")
    sys.exit(0 if ok else 1) if not ok else None
PYEOF
[ $? = 0 ] && pass "I19 coordinate math: oval above keyboard at H=2400/1600" || fail "I19 coordinate math bad"
grep -q "if (barShown) { hideInputBar(true); return; }" $SRC/OverlayService.java \
  && grep -q "showKeyboard(barInput)" $SRC/OverlayService.java \
  && pass "I19 pill tap toggles oval; tap oval reopens keyboard" || fail "I19 toggle/reopen missing"
[ "$PW" -le 112 ] && grep -q '"打字中"' $SRC/OverlayService.java \
  && pass "I19 打字中 pill width ${PW}dp <= 112dp cap (status icons clear)" || fail "I19 pill too wide while typing"

# I20 v3.4 thinking effort high (user 2026-12-22: 思考强度换成高).
# Official DeepSeek field reasoning_effort=high + thinking enabled;
# model stays deepseek-flash, positioning untouched.
grep -q 'body.put("reasoning_effort", "high")' $SRC/DeepSeekClient.java \
  && grep -q '"thinking"' $SRC/DeepSeekClient.java \
  && grep -q '"enabled"' $SRC/DeepSeekClient.java \
  && pass "I20 reasoning_effort=high + thinking enabled" || fail "I20 effort not high"
grep -q 'MODEL = "deepseek-flash"' $SRC/DeepSeekClient.java \
  && pass "I20 model stays deepseek-flash" || fail "I20 model changed"

# I21 v3.5 in-app GitHub update (user agreed public update 2026-12-22).
# version.json from public repo, download only on tap, same-signing
# upgrade keeps Key/permissions, installer permission guided.
grep -q "raw.githubusercontent.com/huzhili487-sketch/shuaige-floating-assistant/main/version.json" $SRC/Updater.java \
  && grep -q "versionCode" $SRC/Updater.java \
  && pass "I21 update checks public repo version.json" || fail "I21 update URL missing"
grep -q "downloadAndInstall" $SRC/MainActivity.java && grep -q "检查更新" $SRC/MainActivity.java \
  && pass "I21 settings 检查更新 + download buttons" || fail "I21 update UI missing"
grep -q "canRequestPackageInstalls" $SRC/Updater.java \
  && grep -q "ACTION_MANAGE_UNKNOWN_APP_SOURCES" $SRC/Updater.java \
  && grep -q "FLAG_GRANT_READ_URI_PERMISSION" $SRC/Updater.java \
  && pass "I21 install permission guided + FileProvider grant" || fail "I21 install path incomplete"
grep -q "ApkProvider" AndroidManifest.xml && grep -q "REQUEST_INSTALL_PACKAGES" AndroidManifest.xml \
  && pass "I21 provider + install permission in manifest" || fail "I21 manifest update entries missing"

# I22 v3.6 base64 auto-update (GitHub push channel is UTF-8 only, APK
# binary cannot be pushed; user chose base64 route 2026-12-22).
# App stream-decodes .apk.b64, verifies package+signing cert (+sha256
# when published) before handing to installer. Never install foreign.
grep -q 'endsWith(".b64")' $SRC/Updater.java \
  && grep -q "Base64.getMimeDecoder().wrap" $SRC/Updater.java \
  && pass "I22 .b64 streaming base64 decode while downloading" || fail "I22 b64 decode missing"
grep -q "verifyApk(out)" $SRC/Updater.java \
  && grep -q "getPackageArchiveInfo" $SRC/Updater.java \
  && grep -q "GET_SIGNING_CERTIFICATES" $SRC/Updater.java \
  && grep -q "签名不一致" $SRC/Updater.java \
  && pass "I22 package+signature verified before install" || fail "I22 apk verification missing"
grep -q '"sha256"' $SRC/Updater.java && grep -q "fileSha256" $SRC/Updater.java \
  && pass "I22 published sha256 checked when present" || fail "I22 sha256 check missing"

# I23 v3.7 Phase-2 代操作 (default OFF, confirm-required, abort-safe)
grep -q "MAX_STEPS = 12" $SRC/ControlService.java \
  && grep -q "parsePlan" $SRC/ControlService.java \
  && pass "I23 agent loop capped at 12 steps" || fail "I23 plan cap missing"
grep -q "showTaskConfirm" $SRC/OverlayService.java \
  && grep -q '"执行"' $SRC/OverlayService.java \
  && grep -q '"取消"' $SRC/OverlayService.java \
  && pass "I23 task confirm card 执行/取消 before loop" || fail "I23 confirm card missing"
grep -q "abortPlan" $SRC/OverlayService.java \
  && grep -q "fgBlocked" $SRC/OverlayService.java \
  && grep -q "Prefs.isBlocked(this, fg)" $SRC/OverlayService.java \
  && pass "I23 blocklist re-checked per step + abort on sensitive app" || fail "I23 abort path missing"
grep -q "isPassword" $SRC/ControlService.java \
  && grep -q "never type passwords" $SRC/ControlService.java \
  && pass "I23 password fields never typed" || fail "I23 password guard missing"
grep -q "代操作（第二阶段，默认关）" $SRC/MainActivity.java \
  && grep -q "ACTION_ACCESSIBILITY_SETTINGS" $SRC/MainActivity.java \
  && pass "I23 settings switch default-off + accessibility guide" || fail "I23 settings section missing"
grep -q "ControlService" AndroidManifest.xml \
  && grep -q "canPerformGestures" res/xml/accessibility_config.xml \
  && pass "I23 accessibility service declared, gestures only" || fail "I23 manifest/config missing"
grep -q "Prefs.controlOn(this)" $SRC/OverlayService.java \
  && grep -q "CONTROL_RULES" $SRC/DeepSeekClient.java \
  && pass "I23 model plan rules only when switch on" || fail "I23 plan gating missing"

grep -q "isControlTrigger" $SRC/OverlayService.java \
  && grep -q "操控后台" $SRC/OverlayService.java \
  && grep -q "帮我完成" $SRC/OverlayService.java \
  && pass "I23 voice/text trigger phrases (both paths via ask)" || fail "I23 trigger phrases missing"
grep -q "停止 agent" $SRC/OverlayService.java \
  && grep -q "0xFFE53935" $SRC/OverlayService.java \
  && grep -q "miniRefresh" $SRC/OverlayService.java \
  && pass "I23 mini preview + red stop + ~1fps refresh" || fail "I23 mini window missing"
grep -q "collapseMini" $SRC/OverlayService.java \
  && grep -q "expandMini" $SRC/OverlayService.java \
  && grep -q "snapMiniToEdge" $SRC/OverlayService.java \
  && grep -q "rainbow" $SRC/OverlayService.java \
  && pass "I23 mini draggable, edge-collapse tab, tap restore, rainbow border" || fail "I23 mini drag/collapse missing"
grep -q "不是后台隔离" $SRC/MainActivity.java \
  && pass "I23 honest: foreground operation, not background isolation" || fail "I23 honesty note missing"

# I24 v3.8 代操作实修 (Antigravity audit; user: 后台操作有点敷衍)
grep -q "realMetrics" $SRC/OverlayService.java \
  && grep -q "getRealMetrics" $SRC/OverlayService.java \
  && pass "I24 tap coords scale by realMetrics = screenshot space" || fail "I24 coordinate space mismatch"
grep -q "requestFreshFrame" $SRC/CaptureService.java \
  && grep -q "requestFreshFrame" $SRC/OverlayService.java \
  && grep -q "380" $SRC/OverlayService.java \
  && pass "I24 fresh clean frame after keyboard close (380ms)" || fail "I24 stale frame risk"
grep -q "FRAME_LOCK" $SRC/CaptureService.java \
  && pass "I24 latestFrame lock vs recycle race" || fail "I24 frame race"
grep -q "controlOn ? 1200" $SRC/DeepSeekClient.java \
  && grep -q "desc" $SRC/DeepSeekClient.java \
  && grep -q "open_app" $SRC/DeepSeekClient.java \
  && pass "I24 control max_tokens 1200 + desc/open_app rules" || fail "I24 control rules thin"
grep -q "planHasMore" $SRC/ControlService.java \
  && grep -q "extractSayIfJson" $SRC/ControlService.java \
  && grep -q "extractSayIfJson" $SRC/OverlayService.java \
  && pass "I24 raw plan JSON never reaches UI/TTS" || fail "I24 JSON leak"
grep -q "typeWithRetry" $SRC/ControlService.java \
  && grep -q "findEditable" $SRC/ControlService.java \
  && grep -q "TYPE_TEXT_VARIATION_PASSWORD" $SRC/ControlService.java \
  && pass "I24 type tap-focus+retry+password variants refused" || fail "I24 type fragile"
grep -q "MiniPreviewView" $SRC/OverlayService.java \
  && grep -q "dodgeMiniIfBlocking" $SRC/OverlayService.java \
  && grep -q "stepDelayMs" $SRC/OverlayService.java \
  && pass "I24 numbered targets + dodge + adaptive delays" || fail "I24 preview/execution thin"
grep -q "step.y < 32" $SRC/OverlayService.java \
  && grep -q "后台操作" $SRC/OverlayService.java \
  && pass "I24 pill-zone guard narrowed + more triggers" || fail "I24 guard/triggers"

# I25 v3.9 real agent loop (user video: typed 美团呢, only chatted)
grep -q "isControlIntent" $SRC/OverlayService.java \
  && grep -q "美团呢" $SRC/OverlayService.java \
  && pass "I25 intent detection, no magic phrase (美团呢 is a task)" || fail "I25 intent missing"
grep -q "agentIterate" $SRC/OverlayService.java \
  && grep -q "agentStep" $SRC/DeepSeekClient.java \
  && grep -q "parseAction" $SRC/ControlService.java \
  && pass "I25 screenshot->one action->execute->verify loop" || fail "I25 agent loop missing"
grep -q "open_app" $SRC/ControlService.java \
  && grep -q "resolvePackage" $SRC/ControlService.java \
  && grep -q "queryIntentActivities" $SRC/ControlService.java \
  && grep -q "com.sankuai.meituan" $SRC/ControlService.java \
  && pass "I25 open_app resolves names+launcher labels, launches directly" || fail "I25 open_app missing"
grep -q "agentStuck" $SRC/OverlayService.java \
  && grep -q "卡住了" $SRC/OverlayService.java \
  && pass "I25 stuck detection + honest report" || fail "I25 stuck handling missing"
grep -q "showTaskConfirm" $SRC/OverlayService.java \
  && grep -q "startAgent" $SRC/OverlayService.java \
  && pass "I25 confirm task once, no per-step confirm" || fail "I25 task confirm missing"
grep -q "Prefs.isBlocked(ctx, pkg)" $SRC/ControlService.java \
  && pass "I25 open_app refuses blocked/sensitive packages" || fail "I25 open_app blocklist missing"

echo
[ $FAIL = 0 ] && echo "ALL INVARIANTS PASS" || echo "INVARIANT FAILURES ABOVE"
exit $FAIL
