MAXIMUS SHOP v1.0 — Быстрый запуск сборки в GitHub Actions (как PAIS / MAXIMUS CLEANER)
======================================================================================

1. Распакуй архив в Termux:
   mkdir -p ~/MAXIMUS_SHOP && unzip -o ~/storage/downloads/MAXIMUS_SHOP_v1.0_src.zip -d ~/MAXIMUS_SHOP
   cd ~/MAXIMUS_SHOP

2. Создай постоянный ключ подписи (один раз, чтобы все обновления ставились поверх):
   keytool -genkeypair -v -keystore ~/maximus_shop.jks -alias maximus_shop -keyalg RSA -keysize 2048 -validity 10000

3. Залей в новый репозиторий GitHub (например maxsimus058/MAXIMUS_SHOP):
   git init -b main
   git add .
   git commit -m "MAXIMUS SHOP v1.0"
   gh repo create maxsimus058/MAXIMUS_SHOP --private --source=. --remote=origin --push

4. Добавь секреты подписи в GitHub Actions (опционально; без них соберётся с debug-подписью):
   base64 -w 0 ~/maximus_shop.jks | gh secret set KEYSTORE_BASE64 -R maxsimus058/MAXIMUS_SHOP
   gh secret set KEYSTORE_PASSWORD -R maxsimus058/MAXIMUS_SHOP
   gh secret set KEY_ALIAS -b "maximus_shop" -R maxsimus058/MAXIMUS_SHOP
   gh secret set KEY_PASSWORD -R maxsimus058/MAXIMUS_SHOP

5. Скачай готовый MAXIMUS_SHOP_v1.0.apk из вкладки Actions -> Build MAXIMUS SHOP APK -> Artifacts.

6. После установки на телефон:
   - Открой MAXIMUS SHOP -> нажми красную плашку «WA OFF» -> включи доступ к уведомлениям для MAXIMUS SHOP.
   - В Настройках уже добавлен контакт «зайка», можно дописать кого угодно кнопкой «+ Добавить».
