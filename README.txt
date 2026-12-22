Data Net (غلاف WebView للبوابة)
1) Android Studio > Open > اختر مجلد datanet_android > انتظر Gradle Sync.
2) غيّر عنوان البوابة (إن لزم) بالسطر PORTAL_URL داخل app/build.gradle.kts ثم Sync.
3) للتجربة: وصّل الموبايل (USB debugging) أو شغّل محاكي > زر Run.
4) لنسخة غوغل بلاي (إلزامي): Build > Generate Signed App Bundle / APK > اختر "Android App Bundle" (مش APK) > أنشئ keystore جديد واحفظه بمكان آمن (لو ضاع ما رح تقدر تحدّث التطبيق أبداً بعدين) > release.
   الملف الناتج (.aab) هو يلي بيترفع لـGoogle Play Console. أما APK (من GitHub Actions تحت) فهو للتجربة بس، غوغل بلاي ما بيقبلو.

بناء بدون Android Studio (GitHub Actions):
1) أنشئ مستودع جديد على github.com (Private).
2) Add file > Upload files > اسحب كل محتويات هذا المجلد (بما فيها المجلد .github) > Commit.
3) تبويب Actions > Build APK > Run workflow (أو يبدأ لحاله بعد الرفع).
4) بعد ~5 دقائق: افتح التشغيل الناجح > Artifacts > DataNet-APK > نزّل الملف وفكّ ضغطو.
