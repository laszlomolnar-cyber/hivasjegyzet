# Hívásjegyzet

Saját Android-app: jegyzetek telefonszámokhoz, amelyek hívás közben felugranak.

## Mit tud
- Jegyzetet írhatsz bármelyik számhoz (névjegyzékből választva, kézzel beírva vagy a „Legutóbbi hívások” listából).
- **Állandó összefoglaló** (📌): ez mindig elöl látszik, pl. „Bérlő, Kossuth u. 12. – beázás, kárbejelentés folyamatban”.
- **Jegyzetnapló**: dátumozott bejegyzések, hosszan nyomva szerkeszthetők vagy törölhetők.
- Amikor a szám hív (vagy te hívod), **felugrik egy kártya** ezekkel: név, szám, hányszor hívott összesen és az elmúlt 30 napban, mikor hívott utoljára, az előző 5 hívás, az összefoglaló és a legutóbbi jegyzetek.
- A kártya **a beszélgetés alatt is fent marad**. A fejlécét húzva mozgathatod, koppintással vagy a „–” gombbal kicsinyítheted, az ✕ gombbal bezárhatod.
- Hívás után a „Jegyzet írása” gombbal rögtön felírhatod a lényeget.
- **Diktálás**: a jegyzetmezők melletti 🎤 gombbal magyarul bediktálhatod a jegyzetet. Hívás vége után a kártyán is megjelenik a „🎤 Diktálás” gomb. Hívás közben nem működik, mert a mikrofont a beszélgetés használja.
- Lezárt képernyőn értesítésként is látszik a jegyzet.
- Minden adat csak a telefonon tárolódik. A „Mentés fájlba” menüponttal biztonsági mentést készíthetsz, telefoncserénél ezt tudod visszaállítani.

## Telepítés (Samsung A52s)
1. Töltsd le a telefonra a `Hivasjegyzet.apk` fájlt (GitHub → Releases).
2. Nyisd meg. Ha a telefon rákérdez, engedélyezd az „Ismeretlen alkalmazások telepítését” ennél a böngészőnél vagy a Saját fájlok appnál.
3. Ha a Play Protect figyelmeztet, válaszd ezt: „További részletek” → „Telepítés mindenképp”. Ezt azért kéri, mert az app nem a Play Áruházból jön.
4. Nyisd meg az appot, és nyomd meg a sárga dobozban a **„Megadom”** gombot. Ismételd addig, amíg el nem tűnik a doboz:
   - Névjegyek, Hívásnapló, Telefon, Értesítések → **Engedélyezés**
   - „Megjelenítés más alkalmazások felett” → kapcsold **be** a Hívásjegyzetnél
   - Akkumulátor-optimalizálás → **Engedélyezés**
5. Samsungon ajánlott még ez is: Beállítások → Akkumulátor → Háttérhasználati korlátok → **Soha nem alvó alkalmazások** → add hozzá a Hívásjegyzetet.
6. Próbáld ki: ⋮ menü → „Próba: kártya megjelenítése”, aztán lépj ki az appból.

Ha egy engedélynél „Korlátozott beállítás” üzenetet kapsz: Beállítások → Alkalmazások → Hívásjegyzet → jobb felső ⋮ → **„Korlátozott beállítások engedélyezése”**, és utána próbáld újra.

## Frissítés
Az új APK-t egyszerűen telepítsd a régi fölé, így a jegyzetek megmaradnak. Az aláíró kulcs nincs a kódban: a GitHub titkos tárolójában van (Settings → Secrets → `SIGNING_KEYSTORE_B64`, `SIGNING_PASSWORD`). Ezeket ne töröld, mert nélkülük az új verzió nem települ a régi fölé.

## Fordítás
- **Automatikusan:** minden GitHubra feltöltött változtatásnál a „APK készítése” folyamat elkészíti az APK-t (Actions fül, illetve Releases).
- **Saját gépen:** nyisd meg a mappát Android Studióban, majd Build → Build APK(s).
