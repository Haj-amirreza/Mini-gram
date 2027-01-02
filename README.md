# Mini Gram

**Mini Gram Native** برای Android 8 و بالاتر روی ARM64 یک برنامهٔ جدا با شناسهٔ `org.minigram.nativeapp.web` است. [سورس و ساخت](docs/NATIVE.md) و [نتایج آزمایش](STATUS.md) را ببینید. فایل‌های CI امضانشده هستند.
در نسخهٔ ۱۳٫۵٫۴ از تنظیمات ← وارد کردن بکاپ، منبع Drive، فایل یا پوشه را انتخاب کنید. پیش از ورود، ماه‌های شمسی و کانال‌ها را مشخص کنید. دریافت خودکار در بخش «بیشتر» اختیاری است و به‌صورت پیش‌فرض خاموش است.


آرشیو محلی غیررسمی با دو مسیر اجرا. در نسخهٔ ۰٫۳ می‌توانید پیوند عمومی manifest.json را وارد و ماه‌ها را جداگانه دریافت کنید. اگر دسترسی مستقیم مرورگر به Drive مسدود بود، از فایل‌های دانلودشده استفاده کنید. برای وضعیت واقعی ساخت و محدودیت‌ها [گزارش تست](STATUS.md) را ببینید.

- [ساخت و دانلود APK آزمایشی](https://github.com/Haj-amirreza/Mini-gram/actions/workflows/offline.yml) از قسمت Artifacts با ورود به GitHub. امضای هر ساخت جداست.
- [اجرای وب](https://haj-amirreza.github.io/Mini-gram/) و [دانلود HTML مستقل](https://github.com/Haj-amirreza/Mini-gram/raw/refs/heads/main/dist/Mini-Gram.html)
- [دانلود بستهٔ وب](https://github.com/Haj-amirreza/Mini-gram/raw/refs/heads/main/dist/Mini-Gram-Web.zip) و [راهنمای اجرا](web/README.md)
- [دانلود بستهٔ سورس اندروید](https://raw.githubusercontent.com/Haj-amirreza/Mini-gram/main/dist/Mini-Gram-Android-Source.zip) و [کد افزونهٔ اندروید](src/) و [ساخت نسخهٔ مستقل](docs/ANDROID.md) و [مسیر سورس کامل](docs/UPSTREAM.md)
- [قرارداد مشترک ماهانه](docs/ARCHIVE_FORMAT.md) و [مجوز منابع](docs/SOURCES.md)

برای آزمودن هستهٔ اندروید روی رایانه با Java 21 و curl از دستور زیر استفاده کنید. بار اول وابستگی‌ها را با کنترل SHA-256 دانلود می‌کند.

    ./run.sh

برای واردکردن آرشیو به SQLite در یک پوشهٔ شخصی خارج از مخزن، مسیر مطلق پوشه و فایل‌ها را بدهید. این ابزار خط فرمان برای تست دادهٔ محلی است و خروجی را در ترمینال نشان می‌دهد.

    ./run.sh /tmp/mini-local /path/to/Telegram-2026-01.zip
    QUERY=سلام ./run.sh /tmp/mini-local /path/to/Telegram-2026-01.zip

برای تست مرورگر با Python، Playwright و Chromium از ریشهٔ پروژه اجرا کنید.

    python test/browser.py

این مخزن عمومی است. هیچ بکاپ، دادهٔ شخصی، session، کلید امضا یا فایل تنظیمات خصوصی را در آن ذخیره نکنید. برنامهٔ آرشیو فایل محلی را می‌خواند و کامل‌بودن بکاپ را تضمین نمی‌کند.
