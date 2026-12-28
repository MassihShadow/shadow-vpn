# Shadow VPN (Android)

اپلیکیشن اختصاصی **Shadow** — کلاینت VPN اندروید ساخته‌شده از روی [2dust/v2rayNG](https://github.com/2dust/v2rayNG) نسخه 2.3.15 با برندینگ سفارشی (مجوز GPL-3.0).

## تغییرات برندینگ (patch/patch.py)
- نام اپ: **Shadow**
- نام پکیج: `com.shadow.vpn`
- نسخه: 1.0.0
- آیکون‌های لانچر اختصاصی (adaptive + legacy + monochrome) در `patch/icons`
- خروجی APK: `Shadow_1.0.0_<abi>.apk`

## ساخت (Build)
`.github/workflows/build.yml` به‌صورت خودکار روی هر push به `main` اجرا می‌شود:
1. سورس v2rayNG تگ 2.3.15 (با ساب‌ماژول‌ها) checkout می‌شود
2. `patch/patch.py` برندینگ را اعمال می‌کند
3. `libhevtun` با NDK کامپایل و `libv2ray.aar` از ریلیزهای AndroidLibXrayLite دانلود می‌شود
4. `assemblePlaystoreRelease` با کلید امضای مخزن (secrets) بیلد می‌شود
5. APKها در **Releases** (تگ `shadow-v1.0.0`) و **Actions artifacts** قرار می‌گیرند

## امضا
کلید امضا به‌صورت secrets نگهداری می‌شود:
`APP_KEYSTORE_BASE64`, `APP_KEYSTORE_PASSWORD`, `APP_KEYSTORE_ALIAS`, `APP_KEYSTORE_KEY_PASSWORD`

## License
کد اصلی: GPL-3.0 © 2dust (v2rayNG). برندینگ و آیکون‌ها: Shadow.
