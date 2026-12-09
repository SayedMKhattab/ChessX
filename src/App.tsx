import { useMemo, useState } from 'react';
import {
  Check,
  Copy,
  Download,
  FileCode2,
  FolderTree,
  Search,
  Terminal,
} from 'lucide-react';
import projectManifest from './data/projectManifest.json';

interface ProjectFileEntry {
  path: string;
  size: number;
  isBinary: boolean;
  content: string | null;
}

type SectionTab = 'overview' | 'files' | 'workflow' | 'install';

const LOGO_URL = '/assets/aistudio/file_000000007fd881f4ad4f4b42812112c5_b840b8f0.webp';

export default function App() {
  const files = projectManifest.files as ProjectFileEntry[];
  const [activeTab, setActiveTab] = useState<SectionTab>('overview');
  const [searchQuery, setSearchQuery] = useState('');
  const [categoryFilter, setCategoryFilter] = useState<'all' | 'kotlin' | 'build' | 'res'>('all');
  const [selectedPath, setSelectedPath] = useState<string>(
    files.find((f) => f.path.endsWith('FloatingAssistantService.kt'))?.path ?? files[0]?.path ?? ''
  );
  const [copiedPath, setCopiedPath] = useState<string | null>(null);
  const [logoFailed, setLogoFailed] = useState(false);

  const filteredFiles = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return files.filter((item) => {
      if (categoryFilter === 'kotlin' && !item.path.endsWith('.kt')) return false;
      if (
        categoryFilter === 'build' &&
        !item.path.endsWith('.kts') &&
        !item.path.endsWith('.yml') &&
        !item.path.endsWith('.sh') &&
        !item.path.endsWith('.properties')
      ) {
        return false;
      }
      if (categoryFilter === 'res' && !item.path.includes('/res/')) return false;
      if (!q) return true;
      return item.path.toLowerCase().includes(q);
    });
  }, [files, searchQuery, categoryFilter]);

  const selectedFile = useMemo(
    () => files.find((f) => f.path === selectedPath) ?? filteredFiles[0] ?? null,
    [files, selectedPath, filteredFiles]
  );

  const kotlinCount = useMemo(() => files.filter((f) => f.path.endsWith('.kt')).length, [files]);
  const testCount = useMemo(() => files.filter((f) => f.path.includes('/src/test/')).length, [files]);

  const handleCopyContent = async (file: ProjectFileEntry) => {
    if (!file.content) return;
    try {
      await navigator.clipboard.writeText(file.content);
      setCopiedPath(file.path);
      setTimeout(() => setCopiedPath(null), 1800);
    } catch {
      setCopiedPath(null);
    }
  };

  return (
    <div className="min-h-screen bg-[#070B14] text-slate-100 flex flex-col">
      {/* 3-Zone Top Bar Contract */}
      <header className="border-b border-slate-800 bg-[#0B111E] px-6 py-4 flex items-center justify-between gap-8">
        <a
          href="#top"
          onClick={(e) => {
            e.preventDefault();
            setActiveTab('overview');
          }}
          className="text-xl font-bold tracking-tight text-[#E2B94B] whitespace-nowrap shrink-0"
        >
          ChessX
        </a>

        <nav className="hidden md:flex items-center gap-6 text-sm font-medium text-slate-300">
          <button
            type="button"
            onClick={() => setActiveTab('overview')}
            className={`whitespace-nowrap shrink-0 pb-0.5 transition-colors cursor-pointer ${
              activeTab === 'overview'
                ? 'text-[#E2B94B] border-b border-[#E2B94B]'
                : 'hover:text-white'
            }`}
          >
            نظرة عامة
          </button>
          <button
            type="button"
            onClick={() => setActiveTab('files')}
            className={`whitespace-nowrap shrink-0 pb-0.5 transition-colors cursor-pointer ${
              activeTab === 'files'
                ? 'text-[#E2B94B] border-b border-[#E2B94B]'
                : 'hover:text-white'
            }`}
          >
            ملفات المشروع
          </button>
          <button
            type="button"
            onClick={() => setActiveTab('workflow')}
            className={`whitespace-nowrap shrink-0 pb-0.5 transition-colors cursor-pointer ${
              activeTab === 'workflow'
                ? 'text-[#E2B94B] border-b border-[#E2B94B]'
                : 'hover:text-white'
            }`}
          >
            بناء APK تلقائياً
          </button>
          <button
            type="button"
            onClick={() => setActiveTab('install')}
            className={`whitespace-nowrap shrink-0 pb-0.5 transition-colors cursor-pointer ${
              activeTab === 'install'
                ? 'text-[#E2B94B] border-b border-[#E2B94B]'
                : 'hover:text-white'
            }`}
          >
            التثبيت على أندرويد
          </button>
        </nav>

        <div className="shrink-0">
          <a
            href="/ChessX-android-project.zip"
            download="ChessX-android-project.zip"
            className="inline-flex items-center gap-2 px-4 py-2 text-xs font-bold bg-[#E2B94B] text-slate-950 rounded-lg hover:bg-[#ecc966] transition-colors whitespace-nowrap shrink-0"
          >
            <Download className="w-4 h-4" />
            <span>تحميل مشروع ChessX.zip</span>
          </a>
        </div>
      </header>

      {/* Mobile Tab Switcher */}
      <div className="md:hidden border-b border-slate-800 bg-[#0B111E] px-4 py-2 flex items-center gap-2 overflow-x-auto">
        {(
          [
            ['overview', 'نظرة عامة'],
            ['files', 'الملفات'],
            ['workflow', 'GitHub Actions'],
            ['install', 'التثبيت'],
          ] as const
        ).map(([key, label]) => (
          <button
            key={key}
            type="button"
            onClick={() => setActiveTab(key)}
            className={`px-3 py-1.5 text-xs font-semibold rounded-md whitespace-nowrap shrink-0 ${
              activeTab === key
                ? 'bg-[#E2B94B]/15 text-[#E2B94B]'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      {/* Main Content */}
      <main className="flex-1 w-full max-w-[1280px] mx-auto px-6 py-8">
        {activeTab === 'overview' && (
          <div className="space-y-8">
            {/* Hero Section */}
            <section className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-stretch border border-slate-800 bg-[#0F1626] rounded-xl p-6 lg:p-8">
              <div className="lg:col-span-8 flex flex-col justify-between space-y-5">
                <div className="space-y-3">
                  <p className="text-xs text-slate-400">
                    Kotlin · Jetpack Compose · Stockfish 16 UCI · Android API 24–35
                  </p>
                  <h1 className="text-3xl lg:text-4xl font-bold text-white leading-tight [text-wrap:balance]">
                    مشروع ChessX الأصلي للأندرويد جاهز للرفع إلى GitHub وبناء APK
                  </h1>
                  <p className="text-sm lg:text-base text-slate-300 leading-relaxed max-w-2xl">
                    تم إنشاء جميع ملفات تطبيق الأندرويد الأصلي بالكامل داخل هذا المستودع، متضمنةً النافذة العائمة عبر{' '}
                    <code className="text-[#E2B94B] text-xs">WindowManager</code>، والخدمة الأمامية، ومحرك قواعد الشطرنج الكامل،
                    وتكامل <code className="text-[#E2B94B] text-xs">Stockfish UCI</code> عبر Android NDK، والمدرب الشخصي العربي
                    بنظام الـ 5 نقاط، وملف سير عمل GitHub Actions لتوليد APK تلقائياً.
                  </p>
                </div>

                <div className="flex flex-wrap items-center gap-3 pt-2">
                  <a
                    href="/ChessX-android-project.zip"
                    download="ChessX-android-project.zip"
                    className="inline-flex items-center gap-2 px-5 py-2.5 text-sm font-bold bg-[#E2B94B] text-slate-950 rounded-lg hover:bg-[#ecc966] transition-colors whitespace-nowrap"
                  >
                    <Download className="w-4 h-4" />
                    <span>تحميل الأرشيف الكامل (ZIP)</span>
                  </a>
                  <button
                    type="button"
                    onClick={() => setActiveTab('files')}
                    className="inline-flex items-center gap-2 px-5 py-2.5 text-sm font-semibold border border-slate-700 text-slate-200 rounded-lg hover:border-slate-500 transition-colors whitespace-nowrap cursor-pointer"
                  >
                    <FolderTree className="w-4 h-4" />
                    <span>تصفح الأكواد المصدرية</span>
                  </button>
                </div>
              </div>

              <div className="lg:col-span-4 flex items-center justify-center">
                {!logoFailed ? (
                  <img
                    src={LOGO_URL}
                    alt="شعار ChessX الرسمي"
                    referrerPolicy="no-referrer"
                    onError={() => setLogoFailed(true)}
                    className="w-56 h-56 lg:w-64 lg:h-64 object-cover rounded-2xl border border-slate-700"
                  />
                ) : (
                  <div className="w-56 h-56 lg:w-64 lg:h-64 rounded-2xl border border-slate-700 bg-[#070B14] flex flex-col items-center justify-center p-6 text-center">
                    <span className="text-3xl font-bold text-[#E2B94B]">ChessX</span>
                    <span className="text-xs text-slate-400 mt-2">مدمج في app/src/main/res/</span>
                  </div>
                )}
              </div>
            </section>

            {/* Quantitative Summary Row */}
            <section className="grid grid-cols-2 lg:grid-cols-4 gap-4">
              <div className="border border-slate-800 bg-[#0F1626] rounded-xl p-4">
                <p className="text-xs text-slate-400">إجمالي ملفات المشروع</p>
                <p className="text-2xl font-bold text-white tabular-nums mt-1">{files.length}</p>
              </div>
              <div className="border border-slate-800 bg-[#0F1626] rounded-xl p-4">
                <p className="text-xs text-slate-400">ملفات Kotlin المصدرية</p>
                <p className="text-2xl font-bold text-[#E2B94B] tabular-nums mt-1">{kotlinCount}</p>
              </div>
              <div className="border border-slate-800 bg-[#0F1626] rounded-xl p-4">
                <p className="text-xs text-slate-400">ملفات اختبارات JUnit</p>
                <p className="text-2xl font-bold text-emerald-400 tabular-nums mt-1">{testCount}</p>
              </div>
              <div className="border border-slate-800 bg-[#0F1626] rounded-xl p-4">
                <p className="text-xs text-slate-400">معماريات Stockfish المدعومة</p>
                <p className="text-2xl font-bold text-white tabular-nums mt-1">3 ABIs</p>
              </div>
            </section>

            {/* Technical Breakdown & Honest Environment Note */}
            <section className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              <div className="border border-slate-800 bg-[#0F1626] rounded-xl p-6 space-y-3">
                <h2 className="text-lg font-bold text-white">01. المكونات المنجزة في تطبيق ChessX</h2>
                <ul className="space-y-2 text-sm text-slate-300 leading-relaxed">
                  <li>
                    <strong className="text-[#E2B94B]">النافذة العائمة:</strong> خدمة أمامية{' '}
                    <code className="text-xs">FloatingAssistantService</code> تدير فقاعة الشعار والرقعة القابلة للسحب وتغيير الحجم والتصغير والإغلاق النظيف.
                  </li>
                  <li>
                    <strong className="text-[#E2B94B]">محرك قواعد الشطرنج:</strong> تبييت قصير وطويل، أخذ بالتجاوز، ترقية البيادق، كش وكش ملك، الحصار، واستيراد/تصدير FEN وPGN.
                  </li>
                  <li>
                    <strong className="text-[#E2B94B]">اتجاه الرقعة:</strong> قطعك دائماً في الأسفل سواء اخترت الأبيض أو الأسود، مع تدوير الإحداثيات والأسهم.
                  </li>
                  <li>
                    <strong className="text-[#E2B94B]">محرك Stockfish + المدرب العربي:</strong> تحليل تدريجي غير محجوب للواجهة، مع التوصية للونك فقط وشرح النقاط الخمس بالعربية.
                  </li>
                </ul>
              </div>

              <div className="border border-slate-800 bg-[#0F1626] rounded-xl p-6 space-y-3">
                <h2 className="text-lg font-bold text-white">02. حالة GitHub وبيئة البناء</h2>
                <p className="text-sm text-slate-300 leading-relaxed">
                  بيئة المعاينة الحالية تعمل داخل حاوية ويب (Node.js) ولا تحتوي على Android SDK أو أداة{' '}
                  <code className="text-xs">git</code> متصلة مباشرة بمستودع خارجي. لذلك تم تجهيز المشروع كاملاً في جذر
                  المستودع مع ملف <code className="text-xs text-[#E2B94B]">.github/workflows/android-build.yml</code> وسكربت{' '}
                  <code className="text-xs text-[#E2B94B]">engine/build_stockfish_android.sh</code>.
                </p>
                <p className="text-sm text-slate-300 leading-relaxed">
                  عند حفظ/مزامنة المشروع إلى مستودع <strong className="text-white">ChessX</strong> عبر تكامل GitHub في AI Studio
                  أو رفع الأرشيف المضغوط، سيقوم <strong className="text-emerald-400">GitHub Actions</strong> بتنزيل Android NDK،
                  وبناء Stockfish الرسمي، وتشغيل اختبارات JUnit، وإنتاج <code className="text-xs">app-debug.apk</code> دون الحاجة لأي أسرار توقيع.
                </p>
              </div>
            </section>
          </div>
        )}

        {activeTab === 'files' && (
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
            {/* Sidebar File Explorer */}
            <aside className="lg:col-span-4 border border-slate-800 bg-[#0F1626] rounded-xl overflow-hidden">
              <div className="p-3 border-b border-slate-800 space-y-2.5">
                <div className="relative">
                  <Search className="w-4 h-4 text-slate-400 absolute right-3 top-1/2 -translate-y-1/2" />
                  <input
                    type="text"
                    value={searchQuery}
                    onChange={(e) => setSearchQuery(e.target.value)}
                    placeholder="ابحث عن ملف (مثل Stockfish أو Chess)..."
                    className="w-full bg-[#070B14] border border-slate-700 rounded-lg pr-9 pl-3 py-2 text-xs text-slate-100 placeholder:text-slate-500 focus:outline-none focus:border-[#E2B94B]"
                  />
                </div>
                <div className="flex items-center gap-1 p-1 bg-[#070B14] rounded-lg">
                  {(
                    [
                      ['all', 'الكل'],
                      ['kotlin', 'Kotlin'],
                      ['build', 'Gradle/CI'],
                      ['res', 'الموارد'],
                    ] as const
                  ).map(([key, label]) => (
                    <button
                      key={key}
                      type="button"
                      onClick={() => setCategoryFilter(key)}
                      className={`flex-1 py-1 text-xs font-medium rounded-md transition-colors cursor-pointer ${
                        categoryFilter === key
                          ? 'bg-[#172236] text-[#E2B94B]'
                          : 'text-slate-400 hover:text-slate-200'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </div>

              <div className="max-h-[560px] overflow-y-auto divide-y divide-slate-800/60" dir="ltr">
                {filteredFiles.length === 0 ? (
                  <div className="p-6 text-center text-xs text-slate-400" dir="rtl">
                    لا توجد ملفات مطابقة للبحث الحالي.
                  </div>
                ) : (
                  filteredFiles.map((file) => {
                    const active = selectedFile?.path === file.path;
                    return (
                      <button
                        key={file.path}
                        type="button"
                        onClick={() => setSelectedPath(file.path)}
                        className={`w-full text-left px-3 py-2.5 text-xs flex items-center justify-between gap-2 transition-colors cursor-pointer ${
                          active
                            ? 'bg-[#172236] text-[#E2B94B] font-medium'
                            : 'text-slate-300 hover:bg-[#131C2E]'
                        }`}
                      >
                        <span className="truncate font-mono">{file.path}</span>
                        <span className="text-[11px] text-slate-500 tabular-nums shrink-0">
                          {file.size >= 1024 ? `${(file.size / 1024).toFixed(1)}K` : `${file.size}B`}
                        </span>
                      </button>
                    );
                  })
                )}
              </div>
            </aside>

            {/* Code Preview Pane */}
            <section className="lg:col-span-8 border border-slate-800 bg-[#0F1626] rounded-xl overflow-hidden">
              {selectedFile ? (
                <>
                  <div
                    className="px-4 py-3 border-b border-slate-800 bg-[#0B111E] flex items-center justify-between gap-4"
                    dir="ltr"
                  >
                    <div className="flex items-center gap-2 min-w-0">
                      <FileCode2 className="w-4 h-4 text-[#E2B94B] shrink-0" />
                      <span className="font-mono text-xs text-slate-200 truncate">
                        {selectedFile.path}
                      </span>
                    </div>
                    {!selectedFile.isBinary && selectedFile.content && (
                      <button
                        type="button"
                        onClick={() => handleCopyContent(selectedFile)}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium bg-[#172236] text-slate-200 rounded-md hover:text-[#E2B94B] transition-colors shrink-0 cursor-pointer"
                      >
                        {copiedPath === selectedFile.path ? (
                          <>
                            <Check className="w-3.5 h-3.5 text-emerald-400" />
                            <span>تم النسخ</span>
                          </>
                        ) : (
                          <>
                            <Copy className="w-3.5 h-3.5" />
                            <span>نسخ</span>
                          </>
                        )}
                      </button>
                    )}
                  </div>

                  {selectedFile.isBinary ? (
                    <div className="p-8 text-center space-y-3">
                      <p className="text-sm text-slate-300">
                        ملف أصل ثنائي ({selectedFile.path}) — مضمّن بالكامل داخل الأرشيف المضغوط.
                      </p>
                      <img
                        src={LOGO_URL}
                        alt="معاينة شعار ChessX"
                        referrerPolicy="no-referrer"
                        className="w-40 h-40 object-cover rounded-xl border border-slate-700 mx-auto"
                      />
                    </div>
                  ) : (
                    <div className="max-h-[560px] overflow-auto bg-[#070B14] p-4" dir="ltr">
                      <pre className="text-xs leading-relaxed text-slate-200 font-mono whitespace-pre">
                        {selectedFile.content}
                      </pre>
                    </div>
                  )}
                </>
              ) : (
                <div className="p-8 text-center text-sm text-slate-400">
                  اختر ملفاً من القائمة الجانبية لعرض محتواه.
                </div>
              )}
            </section>
          </div>
        )}

        {activeTab === 'workflow' && (
          <div className="border border-slate-800 bg-[#0F1626] rounded-xl p-6 space-y-6">
            <div className="flex items-center gap-2">
              <Terminal className="w-5 h-5 text-[#E2B94B]" />
              <h2 className="text-xl font-bold text-white">خطوات رفع المشروع وبناء APK تلقائياً عبر GitHub Actions</h2>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
              <div className="space-y-3">
                <h3 className="text-sm font-bold text-[#E2B94B]">01. الرفع إلى مستودع ChessX</h3>
                <p className="text-sm text-slate-300 leading-relaxed">
                  استخدم ميزة المزامنة مع GitHub داخل AI Studio لدفع الملفات إلى مستودع{' '}
                  <code className="text-xs">ChessX</code>، أو قم بتنزيل ملف ZIP وفك ضغطه ثم نفّذ:
                </p>
                <pre
                  className="bg-[#070B14] border border-slate-800 rounded-lg p-3 text-xs text-slate-200 font-mono overflow-x-auto"
                  dir="ltr"
                >
{`cd ChessX
git init
git add .
git commit -m "Initial ChessX Android project"
git branch -M main
git remote add origin https://github.com/<USERNAME>/ChessX.git
git push -u origin main`}
                </pre>
              </div>

              <div className="space-y-3">
                <h3 className="text-sm font-bold text-[#E2B94B]">02. تنزيل app-debug.apk من GitHub Actions</h3>
                <ol className="list-decimal list-inside space-y-2 text-sm text-slate-300 leading-relaxed">
                  <li>افتح مستودع ChessX على GitHub وانتقل إلى تبويب Actions.</li>
                  <li>يعمل سير العمل Android CI - Build ChessX APK تلقائياً على main و master و pull_request و workflow_dispatch.</li>
                  <li>يقوم تلقائياً بتثبيت JDK 17 و Android SDK 35 و NDK 27 وبناء Stockfish 16 وتشغيل اختبارات الوحدة.</li>
                  <li>بعد انتهاء البناء بنجاح، قم بتنزيل Artifact باسم <code className="text-xs text-emerald-400">ChessX-debug-apk</code> الذي يحتوي على <code className="text-xs">app/build/outputs/apk/debug/app-debug.apk</code>.</li>
                </ol>
              </div>
            </div>
          </div>
        )}

        {activeTab === 'install' && (
          <div className="border border-slate-800 bg-[#0F1626] rounded-xl p-6 space-y-5">
            <h2 className="text-xl font-bold text-white">دليل التثبيت والاستخدام على أندرويد</h2>
            <ol className="list-decimal list-inside space-y-3 text-sm text-slate-300 leading-relaxed">
              <li>نزّل ملف <code className="text-xs text-[#E2B94B]">app-debug.apk</code> من GitHub Actions إلى هاتفك واضغط لتثبيته.</li>
              <li>افتح تطبيق <strong className="text-white">ChessX</strong> واختر لون قطعك (الأبيض أو الأسود) — ستظهر قطعك دائماً في الأسفل.</li>
              <li>اضغط على <strong className="text-emerald-400">تشغيل المساعد</strong> ووافق على إذن الظهور فوق التطبيقات الأخرى وإذن الإشعارات.</li>
              <li>انتقل إلى Chrome أو Chess.com، واضغط على أيقونة ChessX العائمة لفتح الرقعة وتكبيرها أو تحريكها.</li>
              <li>لمراجعة أدوار Chess.com، انسخ FEN أو PGN بعد انتهاء الدور واضغط <strong className="text-[#E2B94B]">لصق FEN</strong> داخل النافذة العائمة.</li>
            </ol>

            <div className="border-t border-slate-800 pt-4 text-xs text-slate-400 leading-relaxed">
              تنبيه اللعب النظيف: تطبيق ChessX يعمل بنافذة مستقلة ولا يقرأ شاشة Chrome أو بيانات Chess.com، ولا يقدّم أي مساعدة تلقائية أثناء المباريات المصنفة المباشرة.
            </div>
          </div>
        )}
      </main>
    </div>
  );
}
