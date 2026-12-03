package dev.jun.gyeot.core;

import java.util.List;

/**
 * 준: "퍼레가 길안내를 자꾸 잘못 알아들어 / 사천역 간이역 가자를 사천집 가자로 알아들어" (2026-12-03): the brain matched a saved place
 * (자주 가는 곳) by a likeness of letters. A saved place stands only when the words say it (SavedPlaces.says); a public place the user
 * named (…역, 터미널, 공항, 학교 …) goes as said (VoiceWords.heardPlace), and the user's own ways of saying a saved place still find it.
 * On the old code this file does not compile (heardPlace, says).
 */
public final class PlaceHeardRegression {
    private static int checks;
    private static void same(String want, String got, String what) {
        if (!want.equals(got)) throw new AssertionError(what + ": want ‘" + want + "’, got ‘" + got + "’");
        checks++;
    }
    private static void yes(boolean ok, String what) { if (!ok) throw new AssertionError(what); checks++; }

    public static void main(String[] args) {
        SavedPlaces.Saved sacheon = new SavedPlaces.Saved(List.of("사천집", "사천 집"), "사천집", "경남 사천시", 35.0, 128.0);
        SavedPlaces.Saved home = new SavedPlaces.Saved(List.of("집", "우리집"), "집", "서울", 37.5, 127.0);
        SavedPlaces.Saved work = new SavedPlaces.Saved(List.of("회사"), "회사", "서울", 37.4, 127.1);
        SavedPlaces.Saved mom = new SavedPlaces.Saved(List.of("엄마집", "엄마네"), "엄마집", "부산", 35.1, 129.0);
        SavedPlaces.Saved school = new SavedPlaces.Saved(List.of("학교"), "학교", "서울", 37.6, 127.0);
        List<SavedPlaces.Saved> places = List.of(sacheon, home, work, mom, school);

        // The report: a station near the saved place's name is not the saved place.
        same("사천역 간이역", VoiceWords.heardPlace("사천집", "사천역 간이역 가자", places), "사천역 간이역 가자");
        same("사천역", VoiceWords.heardPlace("사천집", "퍼레야 사천역 가자", places), "퍼레야, 사천역");
        same("사천공항", VoiceWords.heardPlace("사천집", "사천공항으로 가 줘", places), "an airport");
        same("진주역", VoiceWords.heardPlace("사천집", "진주역 가는 길 알려 줘", places), "another station");
        same("사천중학교", VoiceWords.heardPlace("학교", "사천중학교 가자", places), "a school by its name is not the saved 학교");
        same("사천시외버스터미널", VoiceWords.heardPlace("사천집", "사천시외버스터미널 가자", places), "a bus terminal");

        // The user's own ways of saying a saved place still find it.
        same("사천집", VoiceWords.heardPlace("사천집", "사천집 가자", places), "사천집 said");
        same("사천집", VoiceWords.heardPlace("사천집", "사천 집으로 가자", places), "사천 집 with a space and a particle");
        same("집", VoiceWords.heardPlace("집", "우리 집 가자", places), "우리 집");
        same("집", VoiceWords.heardPlace("집", "집에 가자", places), "집에");
        same("회사", VoiceWords.heardPlace("회사", "회사까지 안내해 줘", places), "회사까지");
        same("엄마집", VoiceWords.heardPlace("엄마집", "엄마네 가자", places), "엄마네 (one of its words)");
        same("엄마집", VoiceWords.heardPlace("엄마집", "엄마 집 가자", places), "엄마 집 with a space");
        same("학교", VoiceWords.heardPlace("학교", "학교 가자", places), "학교 said");

        // Nothing to correct: not a saved place, nothing heard, or no public place named.
        same("사천역", VoiceWords.heardPlace("사천역", "사천역 가자", places), "a public place as given");
        same("사천집", VoiceWords.heardPlace("사천집", "", places), "nothing heard");
        same("사천집", VoiceWords.heardPlace("사천집", "거기 가자", places), "no place named: the brain's reading stays");

        // says: a word of the place, whatever the particle; three syllables or more anywhere; letters in common are not it.
        yes(SavedPlaces.says("사천집으로 안내해 줘", sacheon), "사천집으로");
        yes(!SavedPlaces.says("사천역 간이역 가자", sacheon), "사천역 is not 사천집");
        yes(!SavedPlaces.says("사천중학교 가자", school), "사천중학교 is not 학교");
        yes(SavedPlaces.says("우리 회사로 가자", work), "회사로");
        yes(SavedPlaces.instructions(places).contains("사천역 for 사천집"), "the brain is told a likeness is not the place");

        System.out.println("PlaceHeardRegression: " + checks + " checks passed");
    }
}
