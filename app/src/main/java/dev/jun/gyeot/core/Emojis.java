package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 들퍼레 자판의 이모지 판(준, 2026-12-11: "이모지 넣는것도 없어"): 묶음마다 이름표 하나와 이모지들. 최근 쓴 것은 자판이 메모리에만
 * 둔다(첫 묶음). 안드로이드와 무관한 순수 자바(tools/KeyboardRegression.java).
 */
public final class Emojis {
    private Emojis() {}

    /** {이름표, 이름, 이모지들(띄어쓰기로 나눔)}. */
    public static final String[][] GROUPS = {
        {"😀", "얼굴", "😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😙 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🥵 🥶 🥴 😵 🤯 🤠 🥳 😎 🤓 🧐 😕 😟 🙁 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 💩 🤡 👻 👽 🤖"},
        {"👍", "손", "👍 👎 👌 🤌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ ✋ 🤚 🖐️ 🖖 👋 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💪 🦾 👊 ✊ 🤛 🤜 💅 🤳"},
        {"❤️", "마음", "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💟 💋 💯 💢 💥 💫 💦 💨 💬 💭 💤 ✨ 🔥 ⭐ 🌟 🎉 🎊"},
        {"🐶", "동물", "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🐤 🦆 🦉 🐴 🦄 🐝 🦋 🐌 🐞 🐢 🐍 🐙 🦀 🐠 🐟 🐬 🐳 🦈 🐊 🐘 🦒 🐕 🐈 🌸 🌹 🌻 🌼 🌷 🌱 🌿 🍀 🍁 🍂 🌳 🌈 ☀️ 🌙 ⛅ 🌧️ ❄️ ⛄"},
        {"🍎", "음식", "🍎 🍊 🍋 🍌 🍉 🍇 🍓 🫐 🍒 🍑 🥭 🍍 🥝 🍅 🥑 🌽 🥕 🥔 🍠 🥐 🍞 🧀 🥚 🍳 🥓 🍗 🍖 🌭 🍔 🍟 🍕 🥪 🌮 🍝 🍜 🍲 🍛 🍣 🍱 🥟 🍙 🍚 🍘 🍥 🍢 🍡 🍧 🍨 🍦 🍰 🎂 🍮 🍭 🍬 🍫 🍿 🍩 🍪 ☕ 🍵 🧋 🥤 🍺 🍻 🥂 🍷 🍶 🍾"},
        {"⚽", "활동", "⚽ 🏀 🏈 ⚾ 🎾 🏐 🏓 🏸 🥊 ⛳ 🏊 🚴 🏃 🧘 🎮 🎲 🎯 🎳 🎤 🎧 🎸 🎹 🥁 🎬 🎨 📷 🎁 🎈 🎄 🎃 🏆 🥇"},
        {"🚗", "여행", "🚗 🚕 🚌 🚓 🚑 🚒 🚚 🚲 🛵 🏍️ ✈️ 🚀 🚁 🚢 🚆 🚇 🚉 🗺️ 🏠 🏡 🏢 🏥 🏫 🏪 ⛪ 🏰 🗼 🗽 🏖️ 🏝️ ⛰️ 🏕️ 🌃 🌉 🎡 🎢"},
        {"💡", "물건", "📱 💻 ⌨️ 🖥️ 🖨️ 📺 📻 ⏰ ⌛ 💡 🔦 🔋 🔌 💰 💳 💎 🔑 🔒 🔓 🔨 🛠️ ✂️ 📎 📌 📍 📝 📚 📖 📅 📈 📉 📊 📦 📮 ✉️ 📧 🛒 🎒 👓 🕶️ 👕 👖 👗 👟 👠 🎩 👑 💄 💍 💊 🩹"},
        {"✅", "기호", "✅ ❌ ⭕ ❗ ❓ ‼️ ⁉️ ⚠️ 🚫 ⛔ 🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪ 🔺 🔻 ➡️ ⬅️ ⬆️ ⬇️ ↗️ ↘️ 🔄 🔁 ▶️ ⏸️ ⏹️ 🔊 🔇 🔔 🔕 ♻️ 💲 ➕ ➖ ✖️ ➗ 🆗 🆕 🆓 🔝 🆘 ☑️ ✔️"},
    };

    public static List<String> of(int group) {
        List<String> out = new ArrayList<>();
        for (String e : GROUPS[group][2].split(" ")) if (!e.isEmpty()) out.add(e);
        return out;
    }

    /** 최근 쓴 것 맨 앞으로(같은 것은 하나, {@link #RECENT}개까지). */
    public static final int RECENT = 32;
    public static void used(List<String> recent, String emoji) {
        recent.remove(emoji);
        recent.add(0, emoji);
        while (recent.size() > RECENT) recent.remove(recent.size() - 1);
    }
}
