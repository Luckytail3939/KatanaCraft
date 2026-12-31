package luckytail.katanacraft.combat;

/**
 * 刀のモーション一覧。
 * duration はモーション全体の長さ (ticks)。0 のものは「リアクション」で、
 * サーバーではモーションとして走らせず、アニメーション通知だけに使う。
 *
 * ゆくゆく Player Animation Library を入れるときは、この enum 名と
 * assets/katanacraft/player_animation/*.json のアニメ名を 1:1 で対応させる想定。
 */
public enum KatanaAction {
    LIGHT_1(12),     // 居合で抜刀 → 片手で右上から左下へ袈裟斬り
    LIGHT_2(10),     // 片手で左下から右上へ斬り上げ
    LIGHT_3(14),     // 両手に持ち替えて唐竹割り → 血振りして構える（少し後に納刀）
    FLURRY(20),      // 縦に抜刀 → 燕返し風の三連撃 → 納刀（左長押し）
    HEAVY(26),       // 居合の構え（タメ）→ 片手で横一文字（右クリック）
    DASH_STORM(34),  // 低く構えてタメ → 突進 → 三連撃 + 横二閃（右長押し）
    ART(22),         // 刀固有技（長さは刀ごとに上書き可）

    PARRY(0),        // 弾き成功
    GUARD_IMPACT(0), // 通常ガード
    GUARD_BROKEN(0), // ガード崩し
    EXHAUSTED(0),    // 体幹不足で攻撃できなかった
    EMPOWERED(0),    // 弾きで刀が強化された
    SHEATHE(0),      // 次の入力がなく納刀した（1・2段目、横薙ぎ、ガードの後）
    ULTIMATE(258),     // 奥義（刻断ち）。中身は UltimateManager が進める

    GUARD_UP(0),     // ガードを構えた（構えている間のポーズ。三人称用）
    GUARD_DOWN(0);   // ガードを解いた

    public final int duration;

    KatanaAction(int duration) {
        this.duration = duration;
    }

    public boolean isReaction() {
        return duration == 0;
    }

    public static KatanaAction byId(int id) {
        KatanaAction[] v = values();
        return id >= 0 && id < v.length ? v[id] : LIGHT_1;
    }
}
