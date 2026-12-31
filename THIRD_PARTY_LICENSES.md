# Third-party fonts

The clock widget's faces are drawn with seven bundled typefaces. All seven are licensed
under the **SIL Open Font License, Version 1.1**; the full licence text ships with the app
at `app/src/main/assets/OFL.txt` and is reproduced from the upstream projects.

Each file in `app/src/main/res/font/` is a **subset** of its upstream family, cut down to the
digits, colon, letters and space a clock actually draws (68 KB for the set, against more than 900 KB
for the full families). The OFL permits this, but a modified font may not keep a Reserved
Font Name. Two upstream names are reserved, "DSEG" and "Wallpoet", so those two subsets are
renamed internally to **Calc Segment** and **Clock Stencil**. The other five reserve no name.

| Bundled as | Family | Copyright |
| --- | --- | --- |
| `clock_dot.ttf` | Doto | Copyright 2024 The Doto Project Authors — https://github.com/oliverlalan/Doto |
| `clock_pixel.ttf` | Silkscreen | Copyright 2001 The Silkscreen Project Authors — https://github.com/googlefonts/silkscreen |
| `clock_funky.ttf` | Bungee | Copyright 2023 The Bungee Project Authors — https://github.com/djrrb/Bungee |
| `clock_bubble.ttf` | Fredoka | Copyright 2016 The Fredoka Project Authors — https://github.com/hafontia/Fredoka-One |
| `clock_mono.ttf` | Major Mono Display | Copyright 2018 The Major Mono Project Authors — https://github.com/googlefonts/majormono |
| `clock_led.ttf` | Clock Stencil, cut from Wallpoet | Copyright (c) 6 April 2011 Lars Berggren, with Reserved Font Name Wallpoet |
| `clock_segment.ttf` | Calc Segment, cut from DSEG7 Classic | Copyright (c) 2020 keshikan, with Reserved Font Name "DSEG" — https://github.com/keshikan/DSEG |

Doto and Fredoka are variable fonts upstream; the bundled copies are static instances
(Doto at `ROND=0, wght=700`, Fredoka at `wdth=100, wght=600`) so that they carry no
variation tables into the APK.
