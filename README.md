# ALPHA Shift

اپلیکیشن مستقل اندروید برای مدیریت شیفت‌های دو محل کار، تقویم شمسی و دستیار شخصی ALPHA.

## دامنه نسخه اول
- مدیریت اورژانس ۱۱۵ و درمانگاه تأمین اجتماعی
- ثبت و محاسبه مدت شیفت‌ها، شامل شیفت‌های عبوری از نیمه‌شب
- تقویم شمسی و مدیریت مرخصی در گام‌های بعدی
- رابط کاربری فارسی و پشتیبانی از حالت آفلاین برای قابلیت‌های ضروری

## وضعیت توسعه
- نسخه 0.3.4 به‌عنوان APK آزمایشی ساخته و امضای آن بررسی شده است.
- نسخه 0.3.5: اصلاح اعتبارسنجی ساعت، محاسبه مجموع دقایق کارکرد، و ساخت رکورد شیفت از الگوی اختصاصی هر محل کار.
- نسخه 0.3.6: لایه ذخیره‌سازی محلی و آفلاین رکوردهای شیفت.
- نسخه 0.3.7: تشخیص تداخل زمانی شیفت‌ها و کمبود زمان جابه‌جایی بین محل‌های کار.
- مرحله بعد: اتصال فرم ثبت شیفت به مخزن و نمایش برنامه روزانه/ماهانه.
- این نسخه‌ها هنوز محصول نهایی مدیریت شیفت نیستند.

## ساخت
پروژه با Android Gradle Plugin و Kotlin DSL تنظیم شده است. برای ساخت محلی، Android SDK و Gradle سازگار لازم است.

## Build automation
Pushes to `alpha-shift-foundation` run the Android debug APK build workflow.


## ALPHA Shift 0.4.3

- Live analog clock with a 24-hour digital display on the Jalali calendar screen.
- Voice and photo-assisted shift entry with a review step before saving.
- Clear next-day labels for overnight shifts.
