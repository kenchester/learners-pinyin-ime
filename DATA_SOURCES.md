# Data sources

`scripts/build_dict.py` downloads these and combines them into
`app/src/main/assets/learner_dict.sqlite`. Neither the sources nor the database is part of
this repository, and the MIT License on the code does not apply to them.

| Source | Used for | Terms |
| --- | --- | --- |
| [CC-CEDICT](https://www.mdbg.net/chinese/dictionary?page=cc-cedict) | Words, pinyin, definitions | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) |
| [SUBTLEX-CH](https://www.ugent.be/pp/experimentele-psychologie/en/research/documents/subtlexch) | Word frequencies | No license stated; described as free for research purposes |
| [Make Me a Hanzi](https://github.com/skishore/makemeahanzi) `dictionary.txt` | Character components and hints | LGPL 3.0 or later |
| [complete-hsk-vocabulary](https://github.com/drkameleon/complete-hsk-vocabulary) | HSK 3.0 level tags | MIT |

SUBTLEX-CH citation: Cai, Q., & Brysbaert, M. (2010). SUBTLEX-CH: Chinese Word and Character
Frequencies Based on Film Subtitles. *PLoS ONE*, 5(6), e10729.

## Sharing a built app or database

A built APK contains the database, so sharing one means meeting all of the terms above.
We have found no permission to redistribute the SUBTLEX-CH data. Get it from its authors,
or switch to a frequency source that allows redistribution, before publishing builds.
