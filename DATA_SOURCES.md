# Data sources

`scripts/build_dict.py` downloads these and combines them into
`app/src/main/assets/learner_dict.sqlite`. Neither the sources nor the database is part of
this repository, and the MIT License on the code does not apply to them.

| Source | Used for | Terms |
| --- | --- | --- |
| [CC-CEDICT](https://www.mdbg.net/chinese/dictionary?page=cc-cedict) | Words, pinyin, definitions | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) |
| [SUBTLEX-CH](https://www.ugent.be/pp/experimentele-psychologie/en/research/documents/subtlexch) | Word frequencies | No published license. The authors gave the project owner permission for **free, educational use** (see below) |
| [Make Me a Hanzi](https://github.com/skishore/makemeahanzi) `dictionary.txt` | Character components and hints | LGPL 3.0 or later |
| [complete-hsk-vocabulary](https://github.com/drkameleon/complete-hsk-vocabulary) | HSK 3.0 level tags | MIT |

SUBTLEX-CH citation: Cai, Q., & Brysbaert, M. (2010). SUBTLEX-CH: Chinese Word and Character
Frequencies Based on Film Subtitles. *PLoS ONE*, 5(6), e10729.

## Sharing a built app or database

A built app contains the database, so sharing one means meeting every term above:

- **SUBTLEX-CH:** the project owner obtained the authors' permission to include the frequencies in a free app for
  educational use. That permission does not cover selling the app or using it commercially. If you fork this project for
  anything other than free educational use, ask the authors yourself. Cite: Cai, Q., & Brysbaert, M. (2010), as above.
- **CC-CEDICT** (CC BY-SA 4.0): credit it, and share the resulting dictionary under the same licence. The released
  dictionary is therefore **CC BY-SA 4.0**; it is built from this repository's `scripts/build_dict.py`.
- **Make Me a Hanzi** (LGPL 3.0 or later): the character-parts data is used unmodified in structure; its licence text is at
  <https://github.com/skishore/makemeahanzi/blob/master/COPYING>.
- **complete-hsk-vocabulary** (MIT): credit it. Its own upstream sources are listed in its README.

The app's Setup screen shows these credits. The app's code remains MIT.
