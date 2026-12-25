# Aapki signing key

Ye guide app ke maalik ke liye hai. Ek hi baar karna hai.

## Ye kya hai

Har Android app par ek digital mohar lagti hai. Phone naya update tabhi leta hai jab us par **wahi
mohar** ho jo pehle se lage app par hai. Abhi app par test wali mohar hai, jo sabke paas hai: koi bhi
usse FixoraX ka nakli update bana sakta hai. Apni key banne ke baad ye sirf aap (aur aapka GitHub)
kar sakte hain.

**Do baatein hamesha yaad rakhein:**

- Key ki file ya password **kho gaya** to jin phone par app hai, unhe kabhi update nahi mil payega.
- Key ki file aur password **kisi ko na bhejein**: na Claude ko, na WhatsApp par, na email me.

## Kya chahiye

- Aapka apna computer (Windows, Mac ya Linux)
- Ek pen drive, ya koi doosri surakshit jagah
- Kaagaz aur pen
- GitHub ka wahi account jisme ye project hai

## Windows

1. Start menu me `PowerShell` likhkar kholein.
2. Java chahiye. Android Studio laga hai to Java pehle se hai, ye kadam chhod dein. Warna ye line
   paste karke Enter dabayein:

   ```powershell
   winget install EclipseAdoptium.Temurin.21.JDK
   ```

3. Ye do lines ek-ek karke paste karein:

   ```powershell
   irm https://raw.githubusercontent.com/lovableguyzayed/Fixhora/claude/adoring-clarke-ozw7qb/scripts/make-release-keystore.ps1 -OutFile "$HOME\make-key.ps1"
   powershell -ExecutionPolicy Bypass -File "$HOME\make-key.ps1"
   ```

4. Script khud ek-ek kadam batayegi.

## Mac ya Linux

1. Terminal kholein. Java na ho to [adoptium.net](https://adoptium.net) se Java 21 install karein.
2. Ye do lines ek-ek karke paste karein:

   ```bash
   curl -fsSL -o ~/make-key.sh https://raw.githubusercontent.com/lovableguyzayed/Fixhora/claude/adoring-clarke-ozw7qb/scripts/make-release-keystore.sh
   bash ~/make-key.sh
   ```

3. Script khud ek-ek kadam batayegi.

## Script kya karwati hai

| Kadam | Aap kya karenge |
| :-- | :-- |
| 1 | Naya password sochkar **pehle kaagaz par likhenge**, phir do baar type karenge |
| 2 | `FixoraX-key` folder ki file `fixhora-release.jks` pen drive par copy karenge |
| 3 | GitHub par `RELEASE_KEYSTORE_PASSWORD` naam se password dalenge |
| 4 | GitHub par `RELEASE_KEYSTORE_BASE64` naam se key paste karenge (script use copy karke deti hai) |

Beech me ruk gaye to script dobara chala lein. Wo **doosri key kabhi nahi banati**, sirf GitHub wala
hissa dobara karwati hai.

GitHub par secret dalne ke baad use koi padh nahi sakta, aap bhi nahi. Isliye pen drive wali copy
zaroori hai.

## Uske baad

1. Agle build me [Releases](https://github.com/lovableguyzayed/Fixhora/releases/latest) par do file
   aayengi. **`fixhora-1.0.XX.apk`** asli app hai. `-debug.apk` wali purana preview hai.
2. Purane app me: प्रोफ़ाइल और सेटिंग्स → डेटा सेव करें या वापस लाएँ → copy save karein.
3. Asli app install karein. Dono app saath-saath rahenge, purana apne aap nahi hatega.
4. Asli app me: "बिना खाते के आगे बढ़ें" (Continue as Guest) se andar jaayein, gear dabayein, wahi page kholein aur file
   wapas laayein.
5. Sab dikh jaye, tabhi purana app hatayein.

## Kuch galat ho to

Build ke pehle hi minute me key ki jaanch hoti hai. Galti ho to GitHub ke Actions page par laal
nishaan ke saath saaf likha aata hai ki kaunsa secret theek karna hai. Tab tak naya update nahi
nikalta. Phone par laga app chalta rehta hai.

## Ye bhi jaan lein

- Is project me jo bhi code push kar sakta hai, wo is key se build bana sakta hai. Isliye GitHub account
  par two-factor sign in chalu rakhein, aur push ka haq sirf bharose ke logon ko dein.
- Pehle asli release ke baad key ki pehchaan `keystore/release-fingerprint.txt` me likhi jaati hai. Ye
  raaz nahi hai. Galti se kabhi doosri key lag gayi to build ruk jaayega, phone tak nahi pahunchega.
- Asli key ka matlab ye nahi ki app sabke liye taiyaar hai. OTP abhi bhi screen par dikhta hai aur data
  sirf usi phone par rehta hai (`07_BACKEND_HANDOVER.md`).
