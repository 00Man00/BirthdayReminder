package com.manleo.niannian;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

final class BirthdayWishes {
    enum Tone {
        SHORT("简短"), WARM("温暖"), LIGHT("轻松");

        final String label;

        Tone(String label) {
            this.label = label;
        }
    }

    enum Season {
        ANY("不限季节", "", "", ""),
        SPRING("春天",
                "春风正好，万事舒展。",
                "也把春天的好天气送给你，愿你有空出去走走。",
                "春天的第一件好事，就从这块蛋糕算起。"),
        SUMMER("夏天",
                "夏日明亮，心情清爽。",
                "愿你忙完还有晚风吹，回家有冰冰凉凉的水果等着。",
                "夏天过生日，记得给自己买一杯喜欢的冰饮。"),
        AUTUMN("秋天",
                "秋日晴好，收获满满。",
                "愿你在渐凉的日子里，有热乎乎的饭菜，也有慢慢实现的愿望。",
                "秋天适合收获，今天先收下蛋糕和祝福。"),
        WINTER("冬天",
                "冬日安暖，事事顺心。",
                "愿冬天的灯亮得早一点，回家的路暖一点。",
                "天冷了，生日那份甜可以多吃一口。");

        final String label;
        private final String brief;
        private final String warm;
        private final String light;

        Season(String label, String brief, String warm, String light) {
            this.label = label;
            this.brief = brief;
            this.warm = warm;
            this.light = light;
        }

        static Season forBirthday(LocalDate date) {
            return switch (date.getMonth()) {
                case MARCH, APRIL, MAY -> SPRING;
                case JUNE, JULY, AUGUST -> SUMMER;
                case SEPTEMBER, OCTOBER, NOVEMBER -> AUTUMN;
                case DECEMBER, JANUARY, FEBRUARY -> WINTER;
            };
        }

        String line(Tone tone) {
            return switch (tone) {
                case SHORT -> brief;
                case WARM -> warm;
                case LIGHT -> light;
            };
        }
    }

    enum Relationship {
        GENERAL("通用",
                List.of("生日快乐！新的一岁，平安顺遂。", "祝你生日快乐，每天都有值得开心的小事。"),
                List.of("生日快乐。希望新的一岁里，你有喜欢的事可做，也有喜欢的人陪伴。",
                        "今天想认真跟你说一声生日快乐。愿你过得自在，心里有盼头。"),
                List.of("生日快乐！愿望可以多许几个，今天通通算数。",
                        "生日快乐！愿你新的一岁，好消息比闹钟更早响。")),
        FAMILY("家人",
                List.of("生日快乐！愿你健健康康，天天舒心。", "祝你生日快乐，平安健康，常有笑容。"),
                List.of("又到了你的生日。愿你照顾好自己，想做什么就去做，想休息也尽管休息。",
                        "生日快乐。最想祝你的是身体健康、心里轻松，有空我们再好好吃顿饭。"),
                List.of("生日快乐！今天厨房放假，负责吃饭、切蛋糕就好。",
                        "今天你过生日，蛋糕第一块归你，合照也由你挑。")),
        PARTNER("伴侣",
                List.of("生日快乐，亲爱的。很开心能陪你走进新的一岁。", "生日快乐。愿你自在开心，也愿我们还有很多好日子。"),
                List.of("生日快乐。和你一起过的那些普通日子，我都很喜欢。新的一岁，我们慢慢走。",
                        "今天是你的生日，也是我想再说一次谢谢你来到我生活里的日子。祝你一直能做自己。"),
                List.of("生日快乐！今天想吃什么都听你的，蛋糕也由你先挑。",
                        "生日快乐。新的一岁，请继续预约我一起吃饭、散步和发呆。")),
        CLOSE_FRIEND("好朋友",
                List.of("生日快乐！愿你继续放心做自己。", "好朋友，生日快乐。新的一岁，想做的事都顺顺利利。"),
                List.of("生日快乐。想起和你一起笑到停不下来的时候，还是觉得遇见你真好。",
                        "祝你生日快乐。希望你在压力大的时候记得可以来找我，开心的时候也一样。"),
                List.of("生日快乐！新的一岁，继续做我的好朋友兼甜品搭子。",
                        "祝你生日快乐！愿你遇事都顺，连点外卖都永远选到最好吃的那家。")),
        FRIEND("朋友",
                List.of("生日快乐！愿你日子舒展开，心情常晴。", "祝你新的一岁顺顺利利，生日快乐！"),
                List.of("生日快乐。希望你去想去的地方，见想见的人，也常有一段只留给自己的时间。",
                        "愿你新的一岁有新的期待，也有人记得你的小习惯。生日快乐。"),
                List.of("生日快乐！愿你新的一岁，喜欢的店都开着，想吃的菜都没售罄。",
                        "生日快乐！今天的计划很简单，吃点好吃的，开心久一点。")),
        COLLEAGUE("同事",
                List.of("生日快乐！祝工作顺心，生活自在。", "祝你生日快乐，新的一岁事事顺利。"),
                List.of("生日快乐。谢谢你平时的配合和照应，愿你工作顺心，也有充足的时间留给生活。",
                        "祝你生日快乐。希望新的一岁，忙碌时有人搭把手，休息时能放心休息。"),
                List.of("生日快乐！今天的待办清单，可以先把吃蛋糕放在第一项。",
                        "生日快乐！愿下班准点，好消息也准点到。")),
        CLASSMATE("同学",
                List.of("生日快乐！愿新的一岁，学业和生活都如意。", "老同学，生日快乐！祝你接下来的日子顺顺利利。"),
                List.of("生日快乐。能和你做同学是件值得记住的事，愿你走到哪里都有喜欢的事情可做。",
                        "祝你生日快乐。愿新的一岁里，你有勇气试试新东西，也能安心按自己的步调走。"),
                List.of("生日快乐！今天这门必修课叫快乐，吃完蛋糕就算满分。",
                        "老同学，生日快乐！祝你碰到难题都有思路，遇到好事都赶得上。")),
        CLIENT("客户",
                List.of("祝您生日快乐，身体健康，万事如意。", "祝您生日愉快，新的一岁平安顺遂。"),
                List.of("祝您生日快乐。感谢一直以来的信任，愿您在新的一岁里工作顺利、生活如意。",
                        "在您生日这天，送上一份诚挚的祝福。愿您事业顺心，日常也常有可期待的小事。"),
                List.of("祝您生日快乐！今天留一点时间给自己，尝一块喜欢的蛋糕。",
                        "祝您生日愉快。愿今天多一点好心情，多一份刚刚好的甜。"));

        final String label;
        private final List<String> brief;
        private final List<String> warm;
        private final List<String> light;

        Relationship(String label, List<String> brief, List<String> warm, List<String> light) {
            this.label = label;
            this.brief = brief;
            this.warm = warm;
            this.light = light;
        }

        static Relationship forContact(String stored) {
            if (stored == null) return GENERAL;
            return switch (stored.trim()) {
                case "家人", "妈妈", "母亲", "爸爸", "父亲", "爷爷", "奶奶", "外公", "外婆",
                        "兄弟", "姐妹", "哥哥", "姐姐", "弟弟", "妹妹", "亲人", "亲戚" -> FAMILY;
                case "伴侣", "爱人", "对象", "男朋友", "女朋友", "丈夫", "妻子", "老公", "老婆" -> PARTNER;
                case "好朋友", "好友", "闺蜜", "发小", "挚友" -> CLOSE_FRIEND;
                case "朋友" -> FRIEND;
                case "同事" -> COLLEAGUE;
                case "同学", "老同学" -> CLASSMATE;
                case "客户" -> CLIENT;
                default -> GENERAL;
            };
        }

        List<String> phrases(Tone tone) {
            return switch (tone) {
                case SHORT -> brief;
                case WARM -> warm;
                case LIGHT -> light;
            };
        }
    }

    private BirthdayWishes() { }

    static List<String> forSelection(Relationship relationship, Season season, Tone tone) {
        List<String> phrases = relationship.phrases(tone);
        String seasonalLine = season.line(tone);
        if (seasonalLine.isEmpty()) return phrases;
        if (relationship == Relationship.CLIENT) seasonalLine = seasonalLine.replace("你", "您");
        List<String> wishes = new ArrayList<>(phrases.size());
        for (String phrase : phrases) wishes.add(phrase + seasonalLine);
        return wishes;
    }
}
