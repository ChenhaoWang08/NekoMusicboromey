# 逐项检查结果

每个规模、每个方案各列出 132 项 quality 查询。热轮原始结果和纳秒计时见 [cases.csv](cases.csv)。固定目标按模拟库真实 ID 标注。FIRST 要求首位，ANY@10 要求前十命中，ALL@10 要求前十覆盖全部目标，EMPTY 要求结果总数为零。∅ 表示空内容，z×4096 表示连续 4096 个小写 z。

## 3,000 首 · 方案 A

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1,2981,2957,2933,2909,2885,2861,2837,2813,2789 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 2981,2957,2933,2909,2885,2861,2837,2813,2789,2765 | FAIL |
| 2 | A / infix | `苹果` | ANY@10 1 | 2544,2400,2961,2922,2902,2893,2865,2848,2758,2756 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | ∅ | FAIL |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1,2981,2957,2933,2909,2885,2861,2837,2813,2789 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | ∅ | FAIL |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | ∅ | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | ∅ | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | ∅ | FAIL |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | ∅ | FAIL |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | ∅ | FAIL |
| 14 | C / exact | `5:20` | FIRST 3 | 3,19,15,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | ∅ | FAIL |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,19,15,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | ∅ | FAIL |
| 18 | C / exact | `520` | FIRST 5 | 520 | FAIL |
| 19 | C / prefix | `5:2` | ANY@10 3 | ∅ | FAIL |
| 20 | D / exact | `Sunflower` | FIRST 4 | 2954,2932,2921,2857,2692,2642,2641,2570,2524,2476 | FAIL |
| 21 | D / normalized | `sunflower` | FIRST 4 | 2954,2932,2921,2857,2692,2642,2641,2570,2524,2476 | FAIL |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 2954,2932,2921,2857,2692,2642,2641,2570,2524,2476 | FAIL |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 2954,2570,2042,2990,2987,2980,2973,2965,2956,2932 | FAIL |
| 24 | D / infix | `flower` | ANY@10 4 | 2234 | FAIL |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | ∅ | FAIL |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 2234 | FAIL |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 2975,2968,2947,2898,2734,2702,2661,2615,2590,2567 | FAIL |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | ∅ | FAIL |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 11,10,9 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 542,21,2,2979,2955,2931,2907,2883,2859,2835 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 2157,1372,13 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | 13 | PASS |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | 13 | PASS |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | 13 | PASS |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | 27 | PASS |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 2447 | FAIL |
| 59 | E / id | `2` | FIRST 2 | 2 | PASS |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | ∅ | FAIL |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | ∅ | FAIL |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | ∅ | FAIL |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | ∅ | FAIL |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | ∅ | FAIL |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | ∅ | FAIL |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | ∅ | FAIL |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | ∅ | FAIL |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | ∅ | FAIL |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | ∅ | FAIL |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | ∅ | FAIL |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | ∅ | FAIL |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | ∅ | FAIL |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | ∅ | FAIL |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | ∅ | FAIL |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | ∅ | FAIL |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | ∅ | FAIL |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | ∅ | FAIL |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | ∅ | FAIL |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | ∅ | FAIL |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | ∅ | FAIL |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | ∅ | FAIL |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | ∅ | FAIL |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | ∅ | FAIL |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | ∅ | FAIL |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | ∅ | FAIL |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | ∅ | FAIL |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | ∅ | FAIL |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | ∅ | FAIL |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | ∅ | FAIL |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | ∅ | FAIL |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | ∅ | FAIL |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | ∅ | FAIL |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | ∅ | FAIL |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | ∅ | FAIL |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | ∅ | FAIL |

## 3,000 首 · 方案 B

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,125,533,749,1061,1301,1517,2093,2237,2405 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | ∅ | FAIL |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 2,2008,305,1675,2828,75,147,171,219,243 | PASS |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 2657,85,420,687,713,876,930,1053,1188,1246 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | ∅ | FAIL |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | ∅ | FAIL |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | ∅ | FAIL |
| 14 | C / exact | `5:20` | FIRST 3 | 3 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,343,655,2047,2095,2215,2695,2791,103 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,2954,242,2042,314,673,309,364,892 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20 | FAIL |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | ∅ | FAIL |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 2,21,542 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | ∅ | FAIL |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | ∅ | FAIL |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | ∅ | FAIL |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | ∅ | FAIL |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | ∅ | FAIL |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | ∅ | FAIL |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | ∅ | FAIL |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | ∅ | FAIL |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | ∅ | FAIL |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | ∅ | FAIL |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | ∅ | FAIL |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | ∅ | FAIL |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | ∅ | FAIL |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | ∅ | FAIL |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | ∅ | FAIL |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | ∅ | FAIL |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | ∅ | FAIL |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | ∅ | FAIL |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | ∅ | FAIL |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | ∅ | FAIL |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | ∅ | FAIL |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | ∅ | FAIL |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | ∅ | FAIL |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | ∅ | FAIL |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | ∅ | FAIL |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | ∅ | FAIL |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | ∅ | FAIL |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | ∅ | FAIL |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | ∅ | FAIL |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | ∅ | FAIL |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | ∅ | FAIL |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | ∅ | FAIL |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | ∅ | FAIL |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | ∅ | FAIL |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | ∅ | FAIL |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | ∅ | FAIL |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | ∅ | FAIL |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | ∅ | FAIL |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | ∅ | FAIL |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | ∅ | FAIL |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | ∅ | FAIL |

## 3,000 首 · 方案 C

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,25,293,413,437,605,653,677,773,1085 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | 1 | PASS |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 2,2008,21,22,305,324,1675,2828,411,507 | PASS |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 2657,85,420,687,713,876,930,1053,1188,1246 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | 2,21 | PASS |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | 2,21 | PASS |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | 2,21 | PASS |
| 14 | C / exact | `5:20` | FIRST 3 | 3,15,19,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3,15,19,16 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,15,19,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,15,19,79,223,295,439,511,559 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,23,26,290,2954,242,2042,314,673 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20,4,288,23,121,290,242,578,314,188 | PASS |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | 4,288,23 | PASS |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,23 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 2,21,542 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13,1620,2384,2543,2540,1854,2723,2663,510,1386 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | ∅ | FAIL |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | ∅ | FAIL |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | ∅ | FAIL |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | ∅ | FAIL |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | 5,3,17,18,15,19,82,202,226,47 | FAIL |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | 2076 | PASS |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | 181 | PASS |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | 1694 | PASS |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | 1071 | PASS |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | 352 | PASS |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | 737 | PASS |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | 1242 | PASS |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | 1675 | PASS |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | 93 | PASS |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | 502 | PASS |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | 2879 | PASS |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | 1380 | PASS |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | 2317 | PASS |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | 302 | PASS |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | 639 | PASS |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | 664 | PASS |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | 1025 | PASS |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | 1410 | PASS |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | 619 | PASS |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | 381 | PASS |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | 598 | PASS |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | 1247 | PASS |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | 876 | PASS |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | 2101 | PASS |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | 998 | PASS |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | 1599 | PASS |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | 520 | PASS |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | 2201 | PASS |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | 1026 | PASS |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | 451 | PASS |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | 812 | PASS |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | 1173 | PASS |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | 1294 | PASS |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | 95 | PASS |

## 3,000 首 · 方案 D

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,25,677,821,1421,797,1277,965,365,989 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | 1 | PASS |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 324,22,21,2,2008,1675,411,723,2828,843 | PASS |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 876,1246,1744,1428,420,1188,2821,687,2417,2203 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | 2,21 | PASS |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | 2,21 | PASS |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | 2,21 | PASS |
| 14 | C / exact | `5:20` | FIRST 3 | 3,15,19,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3,15,19,16 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,15,19,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,15,19,991,2383,2215,1255,703,367 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,23,26,2954,2042,242,673,314,2980 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20,4,288,23,242,314,309,124,244,52 | PASS |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | 4,288,23 | PASS |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,23 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 21,542,2 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13,1386,2663,510,2723,1854,2540,2543,1620,2384 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | ∅ | FAIL |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | ∅ | FAIL |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | ∅ | FAIL |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | ∅ | FAIL |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | 5,17,3,18,15,19,174,54,175,151 | FAIL |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | 2076 | PASS |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | 181 | PASS |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | 1694 | PASS |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | 1071 | PASS |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | 352 | PASS |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | 737 | PASS |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | 1242 | PASS |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | 1675 | PASS |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | 93 | PASS |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | 502 | PASS |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | 2879 | PASS |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | 1380 | PASS |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | 2317 | PASS |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | 302 | PASS |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | 639 | PASS |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | 664 | PASS |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | 1025 | PASS |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | 1410 | PASS |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | 619 | PASS |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | 381 | PASS |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | 598 | PASS |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | 1247 | PASS |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | 876 | PASS |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | 2101 | PASS |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | 998 | PASS |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | 1599 | PASS |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | 520 | PASS |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | 2201 | PASS |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | 1026 | PASS |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | 451 | PASS |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | 812 | PASS |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | 1173 | PASS |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | 1294 | PASS |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | 95 | PASS |

## 3,000 首 · 方案 E

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,25,293,413,437,605,653,677,773,1085 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | 1 | PASS |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 2,2008,21,22,305,324,1675,2828,411,507 | PASS |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 2657,85,420,687,713,876,930,1053,1188,1246 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | 2,21 | PASS |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | 2,21 | PASS |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | 2,21 | PASS |
| 14 | C / exact | `5:20` | FIRST 3 | 3,15,19,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3,15,19,16 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,15,19,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,15,19,79,223,295,439,511,559 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,23,26,290,2954,242,2042,314,673 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20,4,288,23,121,290,242,578,314,188 | PASS |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | 4,288,23 | PASS |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,23 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 2,21,542 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13,1620,2384,2543,2540,1854,2723,2663,510,1386 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | ∅ | FAIL |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | ∅ | FAIL |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | ∅ | FAIL |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | ∅ | FAIL |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | 5,3,17,18,15,19,82,202,226,47 | FAIL |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | 2076 | PASS |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | 181 | PASS |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | 1694 | PASS |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | 1071 | PASS |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | 352 | PASS |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | 737 | PASS |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | 1242 | PASS |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | ∅ | FAIL |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | 93 | PASS |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | 502 | PASS |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | ∅ | FAIL |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | 1380 | PASS |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | ∅ | FAIL |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | 302 | PASS |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | 639 | PASS |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | 664 | PASS |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | 1025 | PASS |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | 1410 | PASS |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | 619 | PASS |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | 381 | PASS |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | 598 | PASS |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | 1247 | PASS |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | ∅ | FAIL |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | ∅ | FAIL |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | 998 | PASS |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | 1599 | PASS |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | 520 | PASS |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | 2201 | PASS |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | 1026 | PASS |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | 451 | PASS |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | 812 | PASS |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | 1173 | PASS |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | ∅ | FAIL |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | 95 | PASS |

## 3,000 首 · 方案 F

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,25,293,413,437,605,653,677,773,1085 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | 1 | PASS |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689,25,2117,677,740,741,1109,1181,1493 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 2,2008,21,22,305,324,1675,2828,411,507 | PASS |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 2657,85,420,687,713,876,930,1053,1188,1246 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | 2,21 | PASS |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | 2,21 | PASS |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | 2,21 | PASS |
| 14 | C / exact | `5:20` | FIRST 3 | 3,15,19,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3,15,19,16 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,15,19,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,520,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,15,19,79,223,295,439,511,559 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,23,26,290,2954,242,2042,314,673 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20,4,288,23,121,290,242,578,314,188 | PASS |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | 4,288,23 | PASS |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,23,290,242,2042,314,673,1780,1894 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 2,21,542,1675,723,2067,51,75,99,123 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13,1620,2384,2543,2540,1854,2723,2663,510,1386 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | 13 | PASS |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | 13 | PASS |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | 13 | PASS |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | 27 | PASS |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | 2 | PASS |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | 2076 | PASS |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | 181 | PASS |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | 1694 | PASS |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | 1071 | PASS |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | 352 | PASS |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | 737 | PASS |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | 1242 | PASS |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | 1675 | PASS |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | 93 | PASS |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | 502 | PASS |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | 2879 | PASS |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | 1380 | PASS |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | 2317 | PASS |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | 302 | PASS |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | 639 | PASS |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | 664 | PASS |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | 1025 | PASS |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | 1410 | PASS |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | 619 | PASS |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | 381 | PASS |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | 598 | PASS |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | 1247 | PASS |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | 876 | PASS |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | 2101 | PASS |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | 998 | PASS |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | 1599 | PASS |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | 520 | PASS |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | 2201 | PASS |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | 1026 | PASS |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | 451 | PASS |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | 812 | PASS |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | 1173 | PASS |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | 1294 | PASS |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | 95 | PASS |

## 100,000 首 · 方案 A

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 99989,99965,99941,99917,99893,99869,99845,99821,99797,99773 | FAIL |
| 1 | A / prefix | `小苹` | ANY@10 1 | 99989,99965,99941,99917,99893,99869,99845,99821,99797,99773 | FAIL |
| 2 | A / infix | `苹果` | ANY@10 1 | 99000,99997,99978,99977,99975,99901,99884,99852,99834,99827 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | ∅ | FAIL |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 99989,99965,99941,99917,99893,99869,99845,99821,99797,99773 | FAIL |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | ∅ | FAIL |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 6289,7441,8665,15073,18601,24745,28849,29713,38113,42721 | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 9937,11569,12649,14185,16129,17401,22321,27505,30577,31537 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | ∅ | FAIL |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | ∅ | FAIL |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | ∅ | FAIL |
| 14 | C / exact | `5:20` | FIRST 3 | 3,19,15,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | ∅ | FAIL |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,19,15,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | ∅ | FAIL |
| 18 | C / exact | `520` | FIRST 5 | 520 | FAIL |
| 19 | C / prefix | `5:2` | ANY@10 3 | ∅ | FAIL |
| 20 | D / exact | `Sunflower` | FIRST 4 | 99888,99792,99504,99072,98952,98904,99676,99660,99625,99601 | FAIL |
| 21 | D / normalized | `sunflower` | FIRST 4 | 99888,99792,99504,99072,98952,98904,99676,99660,99625,99601 | FAIL |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 99888,99792,99504,99072,98952,98904,99676,99660,99625,99601 | FAIL |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 99888,99792,99625,99601,99504,99386,99073,99072,98977,98952 | FAIL |
| 24 | D / infix | `flower` | ANY@10 4 | 99888,99792,99625,99504,99073,99072,98952,98904,99433,99217 | FAIL |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | ∅ | FAIL |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 99888,99792,99625,99504,99073,99072,98952,98904,99433,99217 | FAIL |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 99972,99914,99873,99858,99825,99815,99784,99735,99722,99711 | FAIL |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | ∅ | FAIL |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 11,10,9 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 99987,99963,99957,99939,99915,99891,99867,99843,99819,99795 | FAIL |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 95591,93880,92132,89468,88317,85905,84844,83950,80445,79867 | FAIL |
| 53 | E / alias | `zjl` | ANY@10 13 | 13 | PASS |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | 13 | PASS |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | 13 | PASS |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | 27 | PASS |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 99936,99815 | FAIL |
| 59 | E / id | `2` | FIRST 2 | 2 | PASS |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | ∅ | FAIL |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | ∅ | FAIL |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | ∅ | FAIL |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | ∅ | FAIL |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | ∅ | FAIL |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | ∅ | FAIL |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | ∅ | FAIL |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | ∅ | FAIL |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | ∅ | FAIL |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | ∅ | FAIL |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | ∅ | FAIL |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | ∅ | FAIL |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | ∅ | FAIL |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | ∅ | FAIL |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | ∅ | FAIL |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | ∅ | FAIL |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | ∅ | FAIL |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | ∅ | FAIL |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | ∅ | FAIL |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | ∅ | FAIL |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | ∅ | FAIL |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | ∅ | FAIL |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | ∅ | FAIL |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | ∅ | FAIL |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | ∅ | FAIL |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | ∅ | FAIL |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | ∅ | FAIL |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | ∅ | FAIL |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | ∅ | FAIL |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | ∅ | FAIL |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | ∅ | FAIL |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | ∅ | FAIL |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | ∅ | FAIL |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | ∅ | FAIL |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | ∅ | FAIL |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | ∅ | FAIL |

## 100,000 首 · 方案 B

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,99125,15749,53573,101,1373,2357,5957,7469,8501 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544,3264,3768,3816,3912,3960,5088 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | ∅ | FAIL |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689,9578,21698,33002,39602,47929,58394,64345,71065 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 3434,3890,6289,7441,8665,15073,17330,18601,24745,28514 | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 3242,6602,9937,11569,12530,12649,14185,14570,15770,16129 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | ∅ | FAIL |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | ∅ | FAIL |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | ∅ | FAIL |
| 14 | C / exact | `5:20` | FIRST 3 | 3 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,74431,97831,1039,1735,2359,5959,6559,6631 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20 | FAIL |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | ∅ | FAIL |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 18420,2,21,542,4026,7675,9911,23679,24332,29801 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13,11293,25986,28136,43829,95591,38024,45599,14959 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | ∅ | FAIL |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | ∅ | FAIL |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | ∅ | FAIL |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | ∅ | FAIL |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | ∅ | FAIL |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | ∅ | FAIL |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | ∅ | FAIL |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | ∅ | FAIL |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | ∅ | FAIL |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | ∅ | FAIL |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | ∅ | FAIL |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | ∅ | FAIL |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | ∅ | FAIL |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | ∅ | FAIL |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | ∅ | FAIL |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | ∅ | FAIL |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | ∅ | FAIL |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | ∅ | FAIL |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | ∅ | FAIL |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | ∅ | FAIL |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | ∅ | FAIL |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | ∅ | FAIL |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | ∅ | FAIL |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | ∅ | FAIL |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | ∅ | FAIL |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | ∅ | FAIL |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | ∅ | FAIL |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | ∅ | FAIL |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | ∅ | FAIL |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | ∅ | FAIL |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | ∅ | FAIL |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | ∅ | FAIL |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | ∅ | FAIL |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | ∅ | FAIL |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | ∅ | FAIL |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | ∅ | FAIL |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | ∅ | FAIL |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | ∅ | FAIL |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | ∅ | FAIL |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | ∅ | FAIL |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | ∅ | FAIL |

## 100,000 首 · 方案 C

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,25,293,413,437,605,653,677,773,1085 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544,3264,3768,3816,3912,3960,5088 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | 1 | PASS |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689,9578,21698,33002,39602,47929,58394,64345,71065 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 3434,3890,6289,7441,8665,15073,17330,18601,24745,28514 | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 3242,6602,9937,11569,12530,12649,14185,14570,15770,16129 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | 2,21 | PASS |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | 2,21 | PASS |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | 2,21 | PASS |
| 14 | C / exact | `5:20` | FIRST 3 | 3,15,19,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3,15,19,16 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,15,19,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,15,19,79,223,295,439,511,559 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20,4,288,23,121,290,242,578,314,188 | PASS |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | 4,288,23 | PASS |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 18420,2,21,542,4026,7675,9911,23679,24332,29801 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13,11293,25986,28136,43829,95591,38024,45599,14959,15519 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | 6686,20865,17937 | FAIL |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | ∅ | FAIL |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | ∅ | FAIL |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | ∅ | FAIL |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | 5,3,17,18,15,19,82,202,226,47 | FAIL |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | 2076 | PASS |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | 181 | PASS |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | 1694 | PASS |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | 1071 | PASS |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | 352 | PASS |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | 737 | PASS |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | 1242 | PASS |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | 1675 | PASS |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | 93 | PASS |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | 502 | PASS |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | 2879 | PASS |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | 1380 | PASS |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | 2317 | PASS |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | 302 | PASS |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | 639 | PASS |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | 664 | PASS |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | 1025 | PASS |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | 1410 | PASS |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | 619 | PASS |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | 381 | PASS |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | 598 | PASS |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | 1247 | PASS |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | 876 | PASS |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | 2101 | PASS |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | 998 | PASS |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | 1599 | PASS |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | 520 | PASS |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | 2201 | PASS |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | 1026 | PASS |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | 451 | PASS |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | 812 | PASS |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | 1173 | PASS |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | 1294 | PASS |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | 95 | PASS |

## 100,000 首 · 方案 D

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,25,677,821,1421,797,1277,965,365,989 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544,3264,3768,3816,3912,3960,5088 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | 1 | PASS |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689,9578,21698,33002,39602,47929,58394,64345,71065 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 3434,3890,6289,7441,8665,15073,17330,18601,24745,28514 | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 3242,6602,9937,11569,12530,12649,14185,14570,15770,16129 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | 2,21 | PASS |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | 2,21 | PASS |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | 2,21 | PASS |
| 14 | C / exact | `5:20` | FIRST 3 | 3,15,19,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3,15,19,16 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,15,19,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,15,19,63175,37423,31303,9487,703,367 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20,4,288,23,242,314,309,124,244,52 | PASS |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | 4,288,23 | PASS |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 4026,23679,9911,63327,21,76672,80589,542,2,24332 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 14959,45599,13,95591,11293,25986,43829,28136,38024,1386 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | 6686,17937,20865 | FAIL |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | ∅ | FAIL |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | ∅ | FAIL |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | ∅ | FAIL |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | 5,17,3,18,15,19,174,54,175,151 | FAIL |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | 2076 | PASS |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | 181 | PASS |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | 1694 | PASS |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | 1071 | PASS |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | 352 | PASS |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | 737 | PASS |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | 1242 | PASS |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | 1675 | PASS |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | 93 | PASS |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | 502 | PASS |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | 2879 | PASS |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | 1380 | PASS |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | 2317 | PASS |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | 302 | PASS |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | 639 | PASS |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | 664 | PASS |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | 1025 | PASS |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | 1410 | PASS |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | 619 | PASS |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | 381 | PASS |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | 598 | PASS |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | 1247 | PASS |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | 876 | PASS |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | 2101 | PASS |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | 998 | PASS |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | 1599 | PASS |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | 520 | PASS |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | 2201 | PASS |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | 1026 | PASS |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | 451 | PASS |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | 812 | PASS |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | 1173 | PASS |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | 1294 | PASS |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | 95 | PASS |

## 100,000 首 · 方案 E

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,25,293,413,437,605,653,677,773,1085 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544,3264,3768,3816,3912,3960,5088 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | 1 | PASS |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689,9578,21698,33002,39602,47929,58394,64345,71065 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 3434,3890,6289,7441,8665,15073,17330,18601,24745,28514 | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 3242,6602,9937,11569,12530,12649,14185,14570,15770,16129 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | 2,21 | PASS |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | 2,21 | PASS |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | 2,21 | PASS |
| 14 | C / exact | `5:20` | FIRST 3 | 3,15,19,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3,15,19,16 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,15,19,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,15,19,79,223,295,439,511,559 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20,4,288,23,121,290,242,578,314,188 | PASS |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | 4,288,23 | PASS |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 18420,2,21,542,4026,7675,9911,23679,24332,29801 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13,11293,25986,28136,43829,95591,38024,45599,14959,15519 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | 96402,6686,20865,17937 | FAIL |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | ∅ | FAIL |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | ∅ | FAIL |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | ∅ | FAIL |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | 5,3,17,18,15,19,82,202,226,47 | FAIL |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | 2076 | PASS |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | 181 | PASS |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | 1694 | PASS |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | 1071 | PASS |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | 352 | PASS |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | 737 | PASS |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | 1242 | PASS |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | ∅ | FAIL |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | 93 | PASS |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | 502 | PASS |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | ∅ | FAIL |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | 1380 | PASS |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | ∅ | FAIL |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | 302 | PASS |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | 639 | PASS |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | 664 | PASS |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | 1025 | PASS |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | 1410 | PASS |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | 619 | PASS |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | 381 | PASS |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | 598 | PASS |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | 1247 | PASS |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | ∅ | FAIL |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | ∅ | FAIL |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | 998 | PASS |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | 1599 | PASS |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | 520 | PASS |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | 2201 | PASS |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | 1026 | PASS |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | 451 | PASS |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | 812 | PASS |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | 1173 | PASS |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | ∅ | FAIL |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | 95 | PASS |

## 100,000 首 · 方案 F

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,25,293,413,437,605,653,677,773,1085 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544,3264,3768,3816,3912,3960,5088 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | 1 | PASS |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689,9578,21698,33002,39602,47929,58394,64345,71065 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 3434,3890,6289,7441,8665,15073,17330,18601,24745,28514 | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 3242,6602,9937,11569,12530,12649,14185,14570,15770,16129 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | 2,21 | PASS |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | 2,21 | PASS |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | 2,21 | PASS |
| 14 | C / exact | `5:20` | FIRST 3 | 3,15,19,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3,15,19,16 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,15,19,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,520,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,15,19,79,223,295,439,511,559 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20,4,288,23,121,290,242,578,314,188 | PASS |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | 4,288,23 | PASS |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 18420,2,21,542,4026,7675,9911,23679,24332,29801 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13,11293,25986,28136,43829,95591,38024,45599,14959,15519 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | 6686,20865,17937,13 | PASS |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | 13 | PASS |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | 13 | PASS |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | 27 | PASS |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | 2 | PASS |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | 2076 | PASS |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | 181 | PASS |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | 1694 | PASS |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | 1071 | PASS |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | 352 | PASS |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | 737 | PASS |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | 1242 | PASS |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | 1675 | PASS |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | 93 | PASS |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | 502 | PASS |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | 2879 | PASS |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | 1380 | PASS |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | 2317 | PASS |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | 302 | PASS |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | 639 | PASS |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | 664 | PASS |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | 1025 | PASS |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | 1410 | PASS |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | 619 | PASS |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | 381 | PASS |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | 598 | PASS |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | 1247 | PASS |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | 876 | PASS |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | 2101 | PASS |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | 998 | PASS |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | 1599 | PASS |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | 520 | PASS |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | 2201 | PASS |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | 1026 | PASS |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | 451 | PASS |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | 812 | PASS |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | 1173 | PASS |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | 1294 | PASS |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | 95 | PASS |

## 1,000,000 首 · 方案 A

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 999989,999965,999941,999917,999893,999869,999845,999821,999797,999773 | FAIL |
| 1 | A / prefix | `小苹` | ANY@10 1 | 999989,999965,999941,999917,999893,999869,999845,999821,999797,999773 | FAIL |
| 2 | A / infix | `苹果` | ANY@10 1 | 999840,999168,999933,999925,999884,999855,999853,999837,999809,999806 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | ∅ | FAIL |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 999989,999965,999941,999917,999893,999869,999845,999821,999797,999773 | FAIL |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | ∅ | FAIL |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | ∅ | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 999674,999169 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | ∅ | FAIL |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | ∅ | FAIL |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | ∅ | FAIL |
| 14 | C / exact | `5:20` | FIRST 3 | 3,19,15,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | ∅ | FAIL |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,19,15,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | ∅ | FAIL |
| 18 | C / exact | `520` | FIRST 5 | 520 | FAIL |
| 19 | C / prefix | `5:2` | ANY@10 3 | ∅ | FAIL |
| 20 | D / exact | `Sunflower` | FIRST 4 | 998784,999958,999892,999757,999721,999650,999434,999097,999076,999073 | FAIL |
| 21 | D / normalized | `sunflower` | FIRST 4 | 998784,999958,999892,999757,999721,999650,999434,999097,999076,999073 | FAIL |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 998784,999958,999892,999757,999721,999650,999434,999097,999076,999073 | FAIL |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 999721,999097,999073,998784,998594,999988,999969,999964,999958,999940 | FAIL |
| 24 | D / infix | `flower` | ANY@10 4 | 998784,999650,998617 | FAIL |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | ∅ | FAIL |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 998784,999650,998617 | FAIL |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 999996,999993,999813,999763,999761,999710,999708,999635,999577,999520 | FAIL |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | ∅ | FAIL |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 11,10,9 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 999999,999987,999963,999939,999915,999891,999867,999843,999819,999795 | FAIL |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 994304,991146,989532,985196,981589,976222,976219,975630,975359,969017 | FAIL |
| 53 | E / alias | `zjl` | ANY@10 13 | 13 | PASS |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | 13 | PASS |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | 13 | PASS |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | 27 | PASS |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 999425 | FAIL |
| 59 | E / id | `2` | FIRST 2 | 2 | PASS |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | ∅ | FAIL |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | ∅ | FAIL |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | ∅ | FAIL |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | ∅ | FAIL |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | ∅ | FAIL |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | ∅ | FAIL |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | ∅ | FAIL |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | ∅ | FAIL |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | ∅ | FAIL |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | ∅ | FAIL |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | ∅ | FAIL |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | ∅ | FAIL |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | ∅ | FAIL |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | ∅ | FAIL |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | ∅ | FAIL |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | ∅ | FAIL |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | ∅ | FAIL |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | ∅ | FAIL |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | ∅ | FAIL |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | ∅ | FAIL |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | ∅ | FAIL |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | ∅ | FAIL |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | ∅ | FAIL |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | ∅ | FAIL |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | ∅ | FAIL |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | ∅ | FAIL |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | ∅ | FAIL |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | ∅ | FAIL |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | ∅ | FAIL |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | ∅ | FAIL |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | ∅ | FAIL |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | ∅ | FAIL |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | ∅ | FAIL |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | ∅ | FAIL |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | ∅ | FAIL |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | ∅ | FAIL |

## 1,000,000 首 · 方案 B

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,15749,25517,47597,83789,98213,118997,133517,138485,144389 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544,3264,3768,3816,3912,3960,5088 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | ∅ | FAIL |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689,9578,21698,33002,39602,47929,58394,64345,71065 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 3434,3890,6289,7441,8665,15073,17330,18601,24745,28514 | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 3242,6602,9937,11569,12530,12649,14185,14570,15770,16129 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | ∅ | FAIL |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | ∅ | FAIL |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | ∅ | FAIL |
| 14 | C / exact | `5:20` | FIRST 3 | 3 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,251239,627847,877951,2359,37423,75127,80551,83551 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20 | FAIL |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | ∅ | FAIL |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 210911,358599,18420,105807,248156,329405,383807,495133,2,21 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13,11293,158168,427988,638227,25986,28136,43829,95591,175797 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | ∅ | FAIL |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | ∅ | FAIL |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | ∅ | FAIL |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | ∅ | FAIL |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | ∅ | FAIL |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | ∅ | FAIL |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | ∅ | FAIL |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | ∅ | FAIL |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | ∅ | FAIL |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | ∅ | FAIL |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | ∅ | FAIL |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | ∅ | FAIL |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | ∅ | FAIL |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | ∅ | FAIL |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | ∅ | FAIL |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | ∅ | FAIL |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | ∅ | FAIL |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | ∅ | FAIL |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | ∅ | FAIL |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | ∅ | FAIL |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | ∅ | FAIL |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | ∅ | FAIL |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | ∅ | FAIL |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | ∅ | FAIL |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | ∅ | FAIL |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | ∅ | FAIL |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | ∅ | FAIL |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | ∅ | FAIL |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | ∅ | FAIL |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | ∅ | FAIL |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | ∅ | FAIL |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | ∅ | FAIL |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | ∅ | FAIL |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | ∅ | FAIL |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | ∅ | FAIL |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | ∅ | FAIL |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | ∅ | FAIL |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | ∅ | FAIL |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | ∅ | FAIL |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | ∅ | FAIL |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | ∅ | FAIL |

## 1,000,000 首 · 方案 C

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,25,293,413,437,605,653,677,773,1085 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544,3264,3768,3816,3912,3960,5088 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | 1 | PASS |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689,9578,21698,33002,39602,47929,58394,64345,71065 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 3434,3890,6289,7441,8665,15073,17330,18601,24745,28514 | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 3242,6602,9937,11569,12530,12649,14185,14570,15770,16129 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | 2,21 | PASS |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | 2,21 | PASS |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | 2,21 | PASS |
| 14 | C / exact | `5:20` | FIRST 3 | 3,15,19,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3,15,19,16 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,15,19,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,15,19,79,223,295,439,511,559 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20,4,288,23,121,290,242,578,314,188 | PASS |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | 4,288,23 | PASS |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 210911,358599,18420,105807,248156,329405,383807,495133,2,21 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13,11293,158168,427988,638227,25986,28136,43829,95591,175797 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | 6686,20865,17937 | FAIL |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | ∅ | FAIL |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | ∅ | FAIL |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | ∅ | FAIL |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | 5,3,17,18,15,19,82,202,226,47 | FAIL |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | 2076 | PASS |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | 181 | PASS |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | 1694 | PASS |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | 1071 | PASS |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | 352 | PASS |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | 737 | PASS |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | 1242 | PASS |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | 1675 | PASS |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | 93 | PASS |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | 502 | PASS |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | 2879 | PASS |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | 1380 | PASS |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | 2317 | PASS |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | 302 | PASS |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | 639 | PASS |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | 664 | PASS |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | 1025 | PASS |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | 1410 | PASS |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | 619 | PASS |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | 381 | PASS |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | 598 | PASS |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | 1247 | PASS |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | 876 | PASS |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | 2101 | PASS |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | 998 | PASS |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | 1599 | PASS |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | 520 | PASS |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | 2201 | PASS |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | 1026 | PASS |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | 451 | PASS |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | 812 | PASS |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | 1173 | PASS |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | 1294 | PASS |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | 95 | PASS |

## 1,000,000 首 · 方案 D

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,25,677,821,1421,797,1277,965,365,989 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544,3264,3768,3816,3912,3960,5088 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | 1 | PASS |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689,9578,21698,33002,39602,47929,58394,64345,71065 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 3434,3890,6289,7441,8665,15073,17330,18601,24745,28514 | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 3242,6602,9937,11569,12530,12649,14185,14570,15770,16129 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | 2,21 | PASS |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | 2,21 | PASS |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | 2,21 | PASS |
| 14 | C / exact | `5:20` | FIRST 3 | 3,15,19,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3,15,19,16 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,15,19,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,15,19,648703,172519,37423,703,367,83551 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20,4,288,23,242,314,309,124,244,52 | PASS |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | 4,288,23 | PASS |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 184429,340319,335274,455107,448094,349454,4026,23679,9911,63327 | FAIL |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 541590,624918,200383,14959,871327,280758,525678,784087,267198,734839 | FAIL |
| 53 | E / alias | `zjl` | ANY@10 13 | 6686,17937,20865 | FAIL |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | ∅ | FAIL |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | ∅ | FAIL |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | ∅ | FAIL |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | 5,17,3,18,15,19,174,54,175,151 | FAIL |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | 2076 | PASS |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | 181 | PASS |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | 1694 | PASS |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | 1071 | PASS |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | 352 | PASS |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | 737 | PASS |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | 1242 | PASS |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | 1675 | PASS |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | 93 | PASS |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | 502 | PASS |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | 2879 | PASS |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | 1380 | PASS |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | 2317 | PASS |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | 302 | PASS |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | 639 | PASS |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | 664 | PASS |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | 1025 | PASS |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | 1410 | PASS |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | 619 | PASS |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | 381 | PASS |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | 598 | PASS |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | 1247 | PASS |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | 876 | PASS |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | 2101 | PASS |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | 998 | PASS |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | 1599 | PASS |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | 520 | PASS |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | 2201 | PASS |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | 1026 | PASS |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | 451 | PASS |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | 812 | PASS |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | 1173 | PASS |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | 1294 | PASS |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | 95 | PASS |

## 1,000,000 首 · 方案 E

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,25,293,413,437,605,653,677,773,1085 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544,3264,3768,3816,3912,3960,5088 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | 1 | PASS |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689,9578,21698,33002,39602,47929,58394,64345,71065 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 3434,3890,6289,7441,8665,15073,17330,18601,24745,28514 | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 3242,6602,9937,11569,12530,12649,14185,14570,15770,16129 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | 2,21 | PASS |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | 2,21 | PASS |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | 2,21 | PASS |
| 14 | C / exact | `5:20` | FIRST 3 | 3,15,19,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3,15,19,16 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,15,19,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,15,19,79,223,295,439,511,559 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20,4,288,23,121,290,242,578,314,188 | PASS |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | 4,288,23 | PASS |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 210911,358599,18420,105807,248156,329405,383807,495133,2,21 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13,11293,158168,427988,638227,25986,28136,43829,95591,175797 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | 824998,935245,96402,274165,302317,322781,536824,904695,203182,618437 | FAIL |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | ∅ | FAIL |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | ∅ | FAIL |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | ∅ | FAIL |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | 5,3,17,18,15,19,82,202,226,47 | FAIL |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | 2076 | PASS |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | 181 | PASS |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | 1694 | PASS |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | 1071 | PASS |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | 352 | PASS |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | 737 | PASS |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | 1242 | PASS |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | ∅ | FAIL |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | 93 | PASS |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | 502 | PASS |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | ∅ | FAIL |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | 1380 | PASS |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | ∅ | FAIL |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | 302 | PASS |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | 639 | PASS |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | 664 | PASS |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | 1025 | PASS |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | 1410 | PASS |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | 619 | PASS |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | 381 | PASS |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | 598 | PASS |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | 1247 | PASS |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | ∅ | FAIL |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | ∅ | FAIL |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | 998 | PASS |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | 1599 | PASS |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | 520 | PASS |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | 2201 | PASS |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | 1026 | PASS |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | 451 | PASS |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | 812 | PASS |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | 1173 | PASS |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | ∅ | FAIL |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | 95 | PASS |

## 1,000,000 首 · 方案 F

| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |
| ---: | --- | --- | --- | --- | --- |
| 0 | A / exact | `小苹果` | FIRST 1 | 1 | PASS |
| 1 | A / prefix | `小苹` | ANY@10 1 | 1,25,293,413,437,605,653,677,773,1085 | PASS |
| 2 | A / infix | `苹果` | ANY@10 1 | 1104,1176,2400,2544,3264,3768,3816,3912,3960,5088 | FAIL |
| 3 | A / fuzzy | `小苹菓` | ANY@10 1 | 1 | PASS |
| 4 | A / normalized | `小蘋果` | FIRST 1 | 1 | PASS |
| 5 | A / alias | `xiao ping guo` | ANY@10 1 | 1,2689,9578,21698,33002,39602,47929,58394,64345,71065 | PASS |
| 6 | B / exact | `Rage Your Dream` | FIRST 2 | 2 | PASS |
| 7 | B / normalized | `rage your dream` | FIRST 2 | 2 | PASS |
| 8 | B / normalized | `RAGE YOUR DREAM` | FIRST 2 | 2 | PASS |
| 9 | B / prefix | `Rage Your` | ANY@10 2 | 3434,3890,6289,7441,8665,15073,17330,18601,24745,28514 | FAIL |
| 10 | B / infix | `Your Dream` | ANY@10 2 | 3242,6602,9937,11569,12530,12649,14185,14570,15770,16129 | FAIL |
| 11 | B / fuzzy | `Rage Your Drean` | ANY@10 2 | 2,21 | PASS |
| 12 | B / fuzzy | `Rage Your Drem` | ANY@10 2 | 2,21 | PASS |
| 13 | B / fuzzy | `Rgae Your Dream` | ANY@10 2 | 2,21 | PASS |
| 14 | C / exact | `5:20` | FIRST 3 | 3,15,19,16 | PASS |
| 15 | C / normalized | `５：２０` | FIRST 3 | 3,15,19,16 | PASS |
| 16 | C / normalized | `5：20` | FIRST 3 | 3,15,19,16 | PASS |
| 17 | C / alias | `五冒号二十` | ANY@10 3 | 3 | PASS |
| 18 | C / exact | `520` | FIRST 5 | 5,520,3 | PASS |
| 19 | C / prefix | `5:2` | ANY@10 3 | 3,18,15,19,79,223,295,439,511,559 | PASS |
| 20 | D / exact | `Sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 21 | D / normalized | `sunflower` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 22 | D / normalized | `SUNFLOWER` | FIRST 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 23 | D / prefix | `Sunflow` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 24 | D / infix | `flower` | ANY@10 4 | 20,4,288,23,121,290,242,578,314,188 | PASS |
| 25 | D / fuzzy | `Sunflawer` | ANY@10 4 | 4,288,23 | PASS |
| 26 | D / alias | `Sun Flower` | ANY@10 4 | 4,288,3552,3600,6552,6648,6960,8424,8712,9000 | PASS |
| 27 | E / empty | `∅` | EMPTY | ∅ | PASS |
| 28 | E / short | `海` | FIRST 29 | 29 | PASS |
| 29 | E / long | `z×4096` | EMPTY | ∅ | PASS |
| 30 | E / exact | `夜空 Dream` | FIRST 7 | 7 | PASS |
| 31 | E / normalized | `Café` | FIRST 6 | 6 | PASS |
| 32 | E / exact | `星🌙光` | FIRST 8 | 8 | PASS |
| 33 | E / exact | `Fly! (Part 2)` | FIRST 12 | 12 | PASS |
| 34 | E / duplicate | `Same Name` | ALL@10 9,10,11 | 9,10,11 | PASS |
| 35 | E / negative | `Qzxvj4476` | EMPTY | ∅ | PASS |
| 36 | E / negative | `XylophoNiq` | EMPTY | ∅ | PASS |
| 37 | E / negative | `ΩΔΨλ` | EMPTY | ∅ | PASS |
| 38 | E / negative | `幽冥β蒸馏塔` | EMPTY | ∅ | PASS |
| 39 | E / negative | `火焰阿尔卑斯` | EMPTY | ∅ | PASS |
| 40 | E / negative | `zerozooqz` | EMPTY | ∅ | PASS |
| 41 | E / negative | `Norwichxx` | EMPTY | ∅ | PASS |
| 42 | E / negative | `Atlantis91` | EMPTY | ∅ | PASS |
| 43 | E / negative | `Telegraph765` | EMPTY | ∅ | PASS |
| 44 | E / negative | `NuhaQX` | EMPTY | ∅ | PASS |
| 45 | E / negative | `NotARealTrack99` | EMPTY | ∅ | PASS |
| 46 | E / negative | `📯🪴🚫` | EMPTY | ∅ | PASS |
| 47 | E / negative | `%_` | EMPTY | ∅ | PASS |
| 48 | E / negative | `-----` | EMPTY | ∅ | PASS |
| 49 | E / negative | `🦋🎸` | EMPTY | ∅ | PASS |
| 50 | E / alias | `RYD` | ANY@10 2 | 210911,358599,18420,105807,248156,329405,383807,495133,2,21 | PASS |
| 51 | E / alias | `qingtian` | ANY@10 13 | 13 | PASS |
| 52 | E / alias | `qt` | ANY@10 13 | 13,11293,158168,427988,638227,25986,28136,43829,95591,175797 | PASS |
| 53 | E / alias | `zjl` | ANY@10 13 | 6686,20865,17937,13 | PASS |
| 54 | E / combo | `晴天 周杰伦` | ANY@10 13 | 13 | PASS |
| 55 | E / combo | `晴天周杰伦` | ANY@10 13 | 13 | PASS |
| 56 | E / lyrics | `海边还留着昨天的约定` | ANY@10 27 | 27 | PASS |
| 57 | E / exact | `星の夜` | FIRST 14 | 14 | PASS |
| 58 | E / exact | `AI` | FIRST 30 | 30 | PASS |
| 59 | E / id | `2` | FIRST 2 | 2 | PASS |
| 60 | H / exact | `春天 小 amvf48` | FIRST 2076 | 2076 | PASS |
| 61 | H / fuzzy | `春天 小 amvfq8` | ANY@10 2076 | 2076 | PASS |
| 62 | H / exact | `Star Your aw0442` | FIRST 181 | 181 | PASS |
| 63 | H / fuzzy | `Star Your aw04q2` | ANY@10 181 | 181 | PASS |
| 64 | H / exact | `Sunflower Rage 4suaxz` | FIRST 1694 | 1694 | PASS |
| 65 | H / fuzzy | `Sunflower Rage 4suaqz` | ANY@10 1694 | 1694 | PASS |
| 66 | H / exact | `苹果 花 zfre6` | FIRST 1071 | 1071 | PASS |
| 67 | H / fuzzy | `苹果 花 zfrq6` | ANY@10 1071 | 1071 | PASS |
| 68 | H / exact | `Love 苹果 3yz06v` | FIRST 352 | 352 | PASS |
| 69 | H / fuzzy | `Love 苹果 3yz0qv` | ANY@10 352 | 352 | PASS |
| 70 | H / exact | `苹果 苹果 2ne0ne` | FIRST 737 | 737 | PASS |
| 71 | H / fuzzy | `苹果 苹果 2ne0qe` | ANY@10 737 | 737 | PASS |
| 72 | H / exact | `カナ Sunflower c5w5v1` | FIRST 1242 | 1242 | PASS |
| 73 | H / fuzzy | `カナ Sunflower c5w5q1` | ANY@10 1242 | 1242 | PASS |
| 74 | H / exact | `Rage Your 7dc1dk` | FIRST 1675 | 1675 | PASS |
| 75 | H / fuzzy | `Rage Your 7dc1qk` | ANY@10 1675 | 1675 | PASS |
| 76 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 77 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 78 | H / exact | `小 Rage 1ph53s` | FIRST 93 | 93 | PASS |
| 79 | H / fuzzy | `小 Rage 1ph5qs` | ANY@10 93 | 93 | PASS |
| 80 | H / exact | `Sunflower 月光 9aks4x` | FIRST 502 | 502 | PASS |
| 81 | H / fuzzy | `Sunflower 月光 9aksqx` | ANY@10 502 | 502 | PASS |
| 82 | H / exact | `Dream Dream fb5po9` | FIRST 2879 | 2879 | PASS |
| 83 | H / fuzzy | `Dream Dream fb5pq9` | ANY@10 2879 | 2879 | PASS |
| 84 | H / exact | `Rain 风 328fy1` | FIRST 1380 | 1380 | PASS |
| 85 | H / fuzzy | `Rain 风 328fq1` | ANY@10 1380 | 1380 | PASS |
| 86 | H / exact | `Sunflower Sunflower 2awn65` | FIRST 2317 | 2317 | PASS |
| 87 | H / fuzzy | `Sunflower Sunflower 2awnq5` | ANY@10 2317 | 2317 | PASS |
| 88 | H / exact | `Rain Sunflower 7zq26w` | FIRST 302 | 302 | PASS |
| 89 | H / fuzzy | `Rain Sunflower 7zq2qw` | ANY@10 302 | 302 | PASS |
| 90 | H / exact | `Time 길 f6s4gg` | FIRST 639 | 639 | PASS |
| 91 | H / fuzzy | `Time 길 f6s4qg` | ANY@10 639 | 639 | PASS |
| 92 | H / exact | `月光 苹果 147qnd` | FIRST 664 | 664 | PASS |
| 93 | H / fuzzy | `月光 苹果 147qqd` | ANY@10 664 | 664 | PASS |
| 94 | H / exact | `Time 苹果 cg16p2` | FIRST 1025 | 1025 | PASS |
| 95 | H / fuzzy | `Time 苹果 cg16q2` | ANY@10 1025 | 1025 | PASS |
| 96 | H / exact | `Your 风 9sugie` | FIRST 1410 | 1410 | PASS |
| 97 | H / fuzzy | `Your 风 9sugqe` | ANY@10 1410 | 1410 | PASS |
| 98 | H / exact | `Your 日落 bdjhma` | FIRST 619 | 619 | PASS |
| 99 | H / fuzzy | `Your 日落 bdjhqa` | ANY@10 619 | 619 | PASS |
| 100 | H / exact | `日落 海岸 awzg2b` | FIRST 836 | 836 | PASS |
| 101 | H / fuzzy | `日落 海岸 awzgqb` | ANY@10 836 | 836 | PASS |
| 102 | H / exact | `花 青空 g0rzaq` | FIRST 381 | 381 | PASS |
| 103 | H / fuzzy | `花 青空 g0rzqq` | ANY@10 381 | 381 | PASS |
| 104 | H / exact | `Love 春天 3i36t5` | FIRST 598 | 598 | PASS |
| 105 | H / fuzzy | `Love 春天 3i36q5` | ANY@10 598 | 598 | PASS |
| 106 | H / exact | `Sun Dream 1am4to` | FIRST 1247 | 1247 | PASS |
| 107 | H / fuzzy | `Sun Dream 1am4qo` | ANY@10 1247 | 1247 | PASS |
| 108 | H / exact | `Your Dream dvynyo` | FIRST 876 | 876 | PASS |
| 109 | H / fuzzy | `Your Dream dvynqo` | ANY@10 876 | 876 | PASS |
| 110 | H / exact | `Apple Sunshine 2q9w2g` | FIRST 2101 | 2101 | PASS |
| 111 | H / fuzzy | `Apple Sunshine 2q9wqg` | ANY@10 2101 | 2101 | PASS |
| 112 | H / exact | `Star Love ecesgn` | FIRST 998 | 998 | PASS |
| 113 | H / fuzzy | `Star Love ecesqn` | ANY@10 998 | 998 | PASS |
| 114 | H / exact | `Star 海岸 5o608s` | FIRST 1599 | 1599 | PASS |
| 115 | H / fuzzy | `Star 海岸 5o60qs` | ANY@10 1599 | 1599 | PASS |
| 116 | H / exact | `Other numeric record` | FIRST 520 | 520 | PASS |
| 117 | H / fuzzy | `Other numeric recoqd` | ANY@10 520 | 520 | PASS |
| 118 | H / exact | `夜 日落 m4ou5` | FIRST 2201 | 2201 | PASS |
| 119 | H / fuzzy | `夜 日落 m4oq5` | ANY@10 2201 | 2201 | PASS |
| 120 | H / exact | `길 海岸 vqbl0` | FIRST 1026 | 1026 | PASS |
| 121 | H / fuzzy | `길 海岸 vqbq0` | ANY@10 1026 | 1026 | PASS |
| 122 | H / exact | `Sunshine Rain 9wso5` | FIRST 451 | 451 | PASS |
| 123 | H / fuzzy | `Sunshine Rain 9wsq5` | ANY@10 451 | 451 | PASS |
| 124 | H / exact | `小 Sunflower 6qw7d` | FIRST 812 | 812 | PASS |
| 125 | H / fuzzy | `小 Sunflower 6qwqd` | ANY@10 812 | 812 | PASS |
| 126 | H / exact | `Time Your 8af5i` | FIRST 1173 | 1173 | PASS |
| 127 | H / fuzzy | `Time Your 8afqi` | ANY@10 1173 | 1173 | PASS |
| 128 | H / exact | `Dream Sunshine 465301` | FIRST 1294 | 1294 | PASS |
| 129 | H / fuzzy | `Dream Sunshine 4653q1` | ANY@10 1294 | 1294 | PASS |
| 130 | H / exact | `Star Rain cfox1n` | FIRST 95 | 95 | PASS |
| 131 | H / fuzzy | `Star Rain cfoxqn` | ANY@10 95 | 95 | PASS |
