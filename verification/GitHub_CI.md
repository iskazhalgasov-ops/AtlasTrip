# GitHub-тағы автоматты тексеру

- Репозиторий: https://github.com/iskazhalgasov-ops/AtlasTrip
- Тексерілген commit: `8d39506663a730769b982c687004f82eea2c7222`.
- Нәтиже: **Success**.
- Іске қосу есебі: https://github.com/iskazhalgasov-ops/AtlasTrip/actions/runs/51045814085
- Орындалған тапсырмалар: `testDebugUnitTest`, `lintDebug`, `assembleDebug`.
- GitHub-та `AtlasTrip-debug` APK артефакті сақталған. Оны жүктеу үшін репозиторийге қолжетімділік керек.

Алғашқы екі іске қосу Android SDK-ның жойылған `tools` пакетін орнату кезінде тоқтады. `android-actions/setup-android@v4` және нақты SDK пакеттері көрсетілгеннен кейін толық құрастыру өтті. Соңғы іске қосу бетінде екі ескерту бар; жасыл нәтиже ескертулер мүлде жоқ дегенді білдірмейді.

Бұл GitHub workflow құрылғы тесттерін орындамайды. Төрт Android тестінің нәтижелері жергілікті эмулятордан алынған және `Android_XML` / `Android_esebi` бумаларында берілген.
