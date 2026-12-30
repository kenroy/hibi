package com.hibi;

import java.time.LocalDate;
import java.time.ZoneId;

/** The 24 solar terms, 72 micro-seasons and principal moon phases, computed for any year in Japan time. */
public final class Astro {
    private Astro() { }

    private static final String[] SEKKI = {
        "立春 Risshun", "雨水 Usui", "啓蟄 Keichitsu", "春分 Shunbun", "清明 Seimei", "穀雨 Kokuu",
        "立夏 Rikka", "小満 Shōman", "芒種 Bōshu", "夏至 Geshi", "小暑 Shōsho", "大暑 Taisho",
        "立秋 Risshū", "処暑 Shosho", "白露 Hakuro", "秋分 Shūbun", "寒露 Kanro", "霜降 Sōkō",
        "立冬 Rittō", "小雪 Shōsetsu", "大雪 Taisetsu", "冬至 Tōji", "小寒 Shōkan", "大寒 Daikan"};

    private static final String[] KO = (
        "東風解凍|East wind melts the ice;黄鶯睍睆|Bush warblers sing;魚上氷|Fish rise from the ice;"
      + "土脉潤起|Rain moistens the soil;霞始靆|Mist starts to linger;草木萌動|Grass and trees bud;"
      + "蟄虫啓戸|Hibernating insects surface;桃始笑|First peach blossoms;菜虫化蝶|Caterpillars become butterflies;"
      + "雀始巣|Sparrows start to nest;桜始開|First cherry blossoms;雷乃発声|Distant thunder;"
      + "玄鳥至|Swallows return;鴻雁北|Wild geese fly north;虹始見|First rainbows;"
      + "葭始生|First reeds sprout;霜止出苗|Frost ends, rice grows;牡丹華|Peonies bloom;"
      + "蛙始鳴|Frogs start singing;蚯蚓出|Worms surface;竹笋生|Bamboo shoots sprout;"
      + "蚕起食桑|Silkworms feast on mulberry;紅花栄|Safflowers bloom;麦秋至|Wheat ripens;"
      + "螳螂生|Praying mantises hatch;腐草為螢|Fireflies rise from the grass;梅子黄|Plums turn yellow;"
      + "乃東枯|Self-heal withers;菖蒲華|Irises bloom;半夏生|Crow-dipper sprouts;"
      + "温風至|Warm winds blow;蓮始開|First lotus blossoms;鷹乃学習|Hawks learn to fly;"
      + "桐始結花|Paulownia trees set seed;土潤溽暑|Earth is damp, air is humid;大雨時行|Great rains fall;"
      + "涼風至|Cool winds blow;寒蝉鳴|Evening cicadas sing;蒙霧升降|Thick fog descends;"
      + "綿柎開|Cotton flowers open;天地始粛|Heat starts to die down;禾乃登|Rice ripens;"
      + "草露白|Dew glistens on grass;鶺鴒鳴|Wagtails sing;玄鳥去|Swallows leave;"
      + "雷乃収声|Thunder ceases;蟄虫坏戸|Insects close their burrows;水始涸|Fields are drained;"
      + "鴻雁来|Wild geese return;菊花開|Chrysanthemums bloom;蟋蟀在戸|Crickets chirp by the door;"
      + "霜始降|First frost;霎時施|Light rains now and then;楓蔦黄|Maples and ivy turn;"
      + "山茶始開|Camellias bloom;地始凍|The ground starts to freeze;金盞香|Daffodils bloom;"
      + "虹蔵不見|Rainbows hide;朔風払葉|North wind strips the leaves;橘始黄|Tachibana turns yellow;"
      + "閉塞成冬|Cold sets in, winter begins;熊蟄穴|Bears retreat to their dens;鱖魚群|Salmon gather upstream;"
      + "乃東生|Self-heal sprouts;麋角解|Deer shed their antlers;雪下出麦|Wheat sprouts under snow;"
      + "芹乃栄|Parsley flourishes;水泉動|Springs thaw;雉始雊|Pheasants start to call;"
      + "款冬華|Butterburs bud;水沢腹堅|Ice thickens on streams;鶏始乳|Hens start laying").split(";");

    /** {kanji, english, solar term} for the day. A season begins on the day (JST) the sun crosses into it. */
    public static String[] season(LocalDate d) {
        double lon = sunLongitude(jd(d, 24));
        int k = (int) Math.floor(norm(lon - 315) / 5) % 72;
        String[] p = KO[k].split("\\|");
        return new String[]{p[0], p[1], SEKKI[k / 3]};
    }

    /** 0 new, 1 first quarter, 2 full, 3 last quarter, or -1 when the day has no principal phase. */
    public static int moonPhase(LocalDate d, ZoneId zone) {
        double a = elongation(midnight(d, zone)), b = elongation(midnight(d.plusDays(1), zone));
        int qa = (int) (a / 90), qb = (int) (b / 90);
        return qa == qb ? -1 : qb % 4;
    }

    /** Julian day of the moment the date begins in a time zone. */
    private static double midnight(LocalDate d, ZoneId zone) { return d.atStartOfDay(zone).toEpochSecond() / 86400.0 + 2440587.5; }
    /** Julian day for an hour of the date in Japan time. */
    private static double jd(LocalDate d, double hourJst) { return d.toEpochDay() + 2440587.5 + (hourJst - 9) / 24.0; }
    private static double norm(double a) { a %= 360; return a < 0 ? a + 360 : a; }
    private static double sin(double deg) { return Math.sin(Math.toRadians(deg)); }

    static double sunLongitude(double jd) {
        double t = (jd + 69 / 86400.0 - 2451545.0) / 36525.0;
        double l0 = 280.46646 + 36000.76983 * t, m = 357.52911 + 35999.05029 * t;
        double c = (1.914602 - 0.004817 * t) * sin(m) + (0.019993 - 0.000101 * t) * sin(2 * m) + 0.000289 * sin(3 * m);
        return norm(l0 + c - 0.00569 - 0.00478 * sin(125.04 - 1934.136 * t));
    }

    private static double moonLongitude(double jd) {
        double t = (jd + 69 / 86400.0 - 2451545.0) / 36525.0;
        double l = 218.3164477 + 481267.88123421 * t, d = 297.8501921 + 445267.1114034 * t;
        double m = 357.5291092 + 35999.0502909 * t, mp = 134.9633964 + 477198.8675055 * t, f = 93.272095 + 483202.0175233 * t;
        return norm(l + 6.288774 * sin(mp) + 1.274027 * sin(2 * d - mp) + 0.658314 * sin(2 * d) + 0.213618 * sin(2 * mp)
                - 0.185116 * sin(m) - 0.114332 * sin(2 * f) + 0.058793 * sin(2 * d - 2 * mp) + 0.057066 * sin(2 * d - m - mp)
                + 0.053322 * sin(2 * d + mp) + 0.045758 * sin(2 * d - m) - 0.040923 * sin(m - mp) - 0.034720 * sin(d)
                - 0.030383 * sin(m + mp) + 0.015327 * sin(2 * d - 2 * f));
    }

    private static double elongation(double jd) { return norm(moonLongitude(jd) - sunLongitude(jd)); }
}
