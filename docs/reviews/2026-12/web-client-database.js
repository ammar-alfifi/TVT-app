class TelegramBackup {
    constructor() {
        // المفاتيح محفوظة في Cloudflare Worker — ليست هنا
        this.apiUrl = config.PROXY_URL + '/telegram';
        this.imgbbUrl = config.PROXY_URL + '/imgbb';

        // Check if we already have a sync code (message id)
        this.syncCode = localStorage.getItem('telegram_sync_code');

        // إعداد الحفظ التلقائي
        this.autoSaveTimeout = null;
        this.isBackingUp = false;
        // منع autoSave مباشرة بعد restore() لتجنب رفع بيانات فارغة
        this.restoreLockUntil = 0;
        this.setupAutoSave();
    }

    isAuthenticated() {
        return !!this.syncCode;
    }

    // ========== طلبات الشبكة مع إعادة المحاولة ==========

    async fetchWithRetry(url, options = {}, retries = 2) {
        let lastError;
        for (let i = 0; i <= retries; i++) {
            try {
                const response = await fetch(url, options);
                // لا نُعيد المحاولة على أخطاء HTTP 4xx (خطأ في البيانات وليس الشبكة)
                // نُعيد المحاولة فقط على 5xx (خطأ سيرفر) أو الأخطاء الشبكية
                if (response.status >= 400 && response.status < 500) {
                    return response; // 4xx — نُرجع فوراً بدون retry
                }
                return response;
            } catch (err) {
                lastError = err;
                console.warn(`محاولة الطلب ${i + 1}/${retries + 1} فشلت:`, err.message);
                if (i < retries) {
                    // انتظار قبل إعادة المحاولة (تدريجي)
                    await new Promise(r => setTimeout(r, 1000 * (i + 1)));
                }
            }
        }
        throw lastError;
    }

    // ========== المزامنة التلقائية (Auto-Save) لمنع فقد البيانات ==========

    setupAutoSave() {
        const self = this;

        // 1. مراقبة التغييرات عبر النوافذ الأخرى (Tabs)
        window.addEventListener('storage', (e) => {
            if (e.key && self.shouldAutoSave(e.key)) {
                self.scheduleAutoSave();
            } else if (!e.key && self.isAuthenticated()) {
                // e.key is null on localStorage.clear()
                self.scheduleAutoSave();
            }
        });

        // 2. اعتراض تعديلات الذاكرة المحلية في نفس النافذة لضمان تحديثات فورية
        const originalSetItem = localStorage.setItem;
        const originalRemoveItem = localStorage.removeItem;
        const originalClear = localStorage.clear;

        localStorage.setItem = function (key, value) {
            originalSetItem.apply(this, arguments);
            if (self.shouldAutoSave(key)) self.scheduleAutoSave();
        };

        localStorage.removeItem = function (key) {
            originalRemoveItem.apply(this, arguments);
            if (self.shouldAutoSave(key)) self.scheduleAutoSave();
        };

        localStorage.clear = function () {
            originalClear.apply(this, arguments);
            if (self.isAuthenticated()) self.scheduleAutoSave();
        };
    }

    shouldAutoSave(key) {
        if (!this.isAuthenticated() || !key) return false;
        // استثناء الملفات المؤقتة وحالة النظام لتقليل استهلاك الإنترنت
        const exclude = ['movie_details_', 'series_details_', 'episode_details_', 'season_details_', 'person_details_', 'person_movie_details_', 'series_summary_', 'omdb_', 'omdb_v2_', 'cached_', 'search_results_', 'telegram_sync_code', 'cloud_username', 'cloud_password_hash', 'cloud_profile_image', 'profile_data_changed', 'profile_last_type', 'profile_last_tab', 'badges_last_check'];
        return !exclude.some(p => key.startsWith(p));
    }

    scheduleAutoSave() {
        if (!this.isAuthenticated()) return;
        // لا تحفظ إذا كنا داخل فترة الحظر بعد restore()
        if (Date.now() < this.restoreLockUntil) {
            console.log('autoSave محجوب مؤقتاً بعد restore() لحماية البيانات');
            return;
        }
        if (this.autoSaveTimeout) {
            clearTimeout(this.autoSaveTimeout);
        }

        // تأخير الحفظ لمدة 5 ثوانٍ لتجميع التعديلات المتتابعة (Debouncing) وتجنب الحظر من سيرفر التيليجرام
        this.autoSaveTimeout = setTimeout(async () => {
            if (this.isBackingUp) {
                // إذا كانت هناك عملية حفظ جارية، أعد الجدولة مرة أخرى لضمان حفظ أحدث نسخة
                this.scheduleAutoSave();
                return;
            }
            try {
                this.isBackingUp = true;
                console.log('تجري المزامنة التلقائية لضمان عدم فقد البيانات...');
                await this.backup(true); // مزامنة صامتة (بدون تنبيهات منبثقة للمستخدم)
            } catch (e) {
                console.warn('فشلت المزامنة التلقائية، سيتم إعادة المحاولة مع التعديل القادم', e);
            } finally {
                this.isBackingUp = false;
            }
        }, 5000);
    }

    // ========== الأمن وتشفير كلمة المرور ==========

    async hashPassword(password) {
        const encoder = new TextEncoder();
        const data = encoder.encode(password);
        const hashBuffer = await crypto.subtle.digest('SHA-256', data);
        const hashArray = Array.from(new Uint8Array(hashBuffer));
        return hashArray.map(b => b.toString(16).padStart(2, '0')).join('');
    }

    // ========== إدارة صورة الملف الشخصي عبر ImgBB ==========

    async uploadToImgBB(file) {
        try {
            const formData = new FormData();
            formData.append('image', file);

            // يمر عبر Worker الذي يضيف المفتاح تلقائياً
            const response = await this.fetchWithRetry(this.imgbbUrl, {
                method: 'POST',
                body: formData
            });

            const result = await response.json();
            if (result.success) {
                const imageUrl = result.data.url;
                localStorage.setItem('cloud_profile_image', imageUrl);
                return imageUrl;
            } else {
                throw new Error(result.error.message || 'فشل رفع الصورة');
            }
        } catch (error) {
            console.error('ImgBB Error:', error);
            throw error;
        }
    }

    getProfile() {
        return {
            username: localStorage.getItem('cloud_username') || '',
            profileImage: localStorage.getItem('cloud_profile_image') || ''
        };
    }

    // ========== تنظيف النسخ القديمة (إبقاء آخر نسختين فقط) ==========
    async cleanupOldBackups(username, keepIds) {
        try {
            const res = await this.fetchWithRetry(`${this.apiUrl}/getUpdates?limit=100&offset=-100`);
            if (!res.ok) return;
            const data = await res.json();
            if (!data.ok || !data.result) return;

            const usernameInCaption = `حساب: ${username}`.toLowerCase();
            
            for (const update of data.result) {
                const msg = update.message || update.channel_post;
                if (!msg || !msg.document) continue;

                const caption = (msg.caption || '').toLowerCase();
                const msgId = msg.message_id.toString();

                // إذا كانت الرسالة تخص المستخدم وليست من النسخ التي نريد الاحتفاظ بها
                if ((caption.includes(usernameInCaption) || caption.includes(username.toLowerCase())) && !keepIds.includes(msgId)) {
                    console.log(`🗑️ تنظيف نسخة قديمة جداً: ${msgId}`);
                    fetch(`${this.apiUrl}/deleteMessage?message_id=${msgId}`).catch(() => {});
                }
            }
        } catch (e) {
            console.warn('Cleanup error:', e);
        }
    }

    // ========== استعادة syncCode من رسائل القناة (Recovery) ==========
    // يُستخدم عندما يكون الـ index فاسداً أو الـ syncCode المحفوظ غير صالح
    async recoverSyncCode(username) {
        console.log(`🔍 جاري البحث عن آخر backup لـ "${username}" في رسائل القناة...`);
        try {
            // getUpdates يُرجع آخر 100 رسالة وصلت للبوت
            const res = await this.fetchWithRetry(`${this.apiUrl}/getUpdates?limit=100&offset=-100`);
            if (!res.ok && res.status !== 200) return null;

            const data = await res.json();
            if (!data.ok || !data.result) return null;

            // نبحث في الرسائل عن ملف backup يحمل caption يحتوي اسم المستخدم
            let foundMsgId = null;
            let foundMsgIdNum = 0;

            for (const update of data.result) {
                const msg = update.message || update.channel_post;
                if (!msg || !msg.document) continue;

                const caption = (msg.caption || '').toLowerCase();
                const usernameInCaption = `حساب: ${username}`.toLowerCase();

                if (caption.includes(usernameInCaption) || caption.includes(username.toLowerCase())) {
                    // نأخذ الأحدث (أكبر message_id)
                    if (msg.message_id > foundMsgIdNum) {
                        foundMsgIdNum = msg.message_id;
                        foundMsgId = msg.message_id.toString();
                    }
                }
            }

            if (foundMsgId) {
                console.log(`✅ وُجد backup للمستخدم "${username}" عند message_id=${foundMsgId}`);
                // تحديث الفهرس تلقائياً بالمعلومة الصحيحة
                await this.updateIndex(username, foundMsgId);
                return foundMsgId;
            }

            console.warn(`⚠️ لم يُعثر على backup للمستخدم "${username}" في آخر 100 رسالة`);
            return null;
        } catch (e) {
            console.warn('recoverSyncCode error:', e);
            return null;
        }
    }

    // ========== إدارة الفهرس (Index) للحسابات ==========

    // الحصول على الفهرس من الرسالة المثبتة في القناة
    async getIndex() {
        try {
            const res = await this.fetchWithRetry(`${this.apiUrl}/getChat`);
            const data = await res.json();

            if (data.ok && data.result.pinned_message && data.result.pinned_message.document) {
                const messageId = data.result.pinned_message.message_id;
                const fileId = data.result.pinned_message.document.file_id;

                const pathRes = await this.fetchWithRetry(`${this.apiUrl}/getFile?file_id=${fileId}`);
                const pathData = await pathRes.json();

                if (pathData.ok) {
                    const filePath = pathData.result.file_path;
                    // يمر عبر Worker بدلاً من CORS proxies الخارجية
                    const fileUrl = `${config.PROXY_URL}/telegram-file/${filePath}`;
                    const r = await this.fetchWithRetry(fileUrl);
                    const jsonText = await r.text();

                    return { messageId, data: JSON.parse(jsonText) };
                }
            }
            return { messageId: null, data: {} };
        } catch (error) {
            console.warn('Index not found or empty:', error);
            return { messageId: null, data: {} };
        }
    }

    async updateIndex(username, messageId) {
        const index = await this.getIndex();
        const val = index.data[username];
        let toDelete = null;

        if (val && val.toString().includes(',')) {
            // تدوير المعرفات (الأحدث، السابق) وحذف الأقدم جداً
            const ids = val.toString().split(',');
            const penultimate = ids[0];
            toDelete = ids[1]; 
            index.data[username] = `${messageId},${penultimate}`;
        } else if (val) {
            index.data[username] = `${messageId},${val}`;
        } else {
            index.data[username] = messageId.toString();
        }

        const blob = new Blob([JSON.stringify(index.data)], { type: 'application/json' });
        const formData = new FormData();
        formData.append('document', blob, 'index.json');
        formData.append('caption', 'CLOUD_INDEX');

        const res = await this.fetchWithRetry(`${this.apiUrl}/sendDocument`, {
            method: 'POST',
            body: formData
        });

        const result = await res.json();
        if (result.ok) {
            await this.fetchWithRetry(`${this.apiUrl}/pinChatMessage?message_id=${result.result.message_id}`);
            if (index.messageId) {
                fetch(`${this.apiUrl}/deleteMessage?message_id=${index.messageId}`).catch(() => {});
            }
            return toDelete;
        }
        throw new Error(result.description || 'فشل تحديث الفهرس');
    }

    // إزالة مستخدم من الفهرس (في حالة فقدان البيانات)
    async removeUsernameFromIndex(username) {
        const index = await this.getIndex();
        if (index.data[username]) {
            delete index.data[username];
            
            const blob = new Blob([JSON.stringify(index.data)], { type: 'application/json' });
            const formData = new FormData();
            formData.append('document', blob, 'index.json');
            formData.append('caption', 'CLOUD_INDEX');

            const res = await this.fetchWithRetry(`${this.apiUrl}/sendDocument`, {
                method: 'POST',
                body: formData
            });

            const result = await res.json();
            if (result.ok) {
                await this.fetchWithRetry(`${this.apiUrl}/pinChatMessage?message_id=${result.result.message_id}`);
                if (index.messageId) {
                    fetch(`${this.apiUrl}/deleteMessage?message_id=${index.messageId}`).catch(() => {});
                }
            }
        }
    }

    // التحقق من وجود اسم المستخدم
    async checkUsername(username) {
        const index = await this.getIndex();
        const val = index.data[username];
        if (val && val.toString().includes(',')) {
            return val.toString().split(',')[0];
        }
        return val || null;
    }

    // ========== التحقق من صحة بيانات الحساب على السيرفر ==========

    async verifyAccountData(syncCode) {
        try {
            const fwRes = await this.fetchWithRetry(`${this.apiUrl}/forwardMessage?message_id=${syncCode}`);
            const httpStatus = fwRes.status;

            // قراءة الجسم بأمان بغض النظر عن كود الحالة HTTP
            let fwData;
            try {
                fwData = await fwRes.json();
            } catch (e) {
                return { valid: false, error: 'استجابة غير صالحة من السيرفر (' + httpStatus + ')', notFound: false };
            }

            // الكشف عن "غير موجود" من كل المصادر الممكنة
            const description = (fwData && fwData.description) ? fwData.description.toLowerCase() : '';
            const isNotFound = httpStatus === 400 || httpStatus === 404 ||
                description.includes('not found') ||
                description.includes('message to forward not found') ||
                description.includes('invalid') ||
                (fwData && fwData.error_code === 400);

            if (!fwData || !fwData.ok) {
                console.warn('forwardMessage failed:', httpStatus, fwData);
                return {
                    valid: false,
                    error: (fwData && fwData.description) || `خطأ ${httpStatus} من السيرفر`,
                    notFound: isNotFound
                };
            }

            if (!fwData.result || !fwData.result.document) {
                // حذف الرسالة المُعاد توجيهها إن وُجدت
                if (fwData.result && fwData.result.message_id) {
                    fetch(`${this.apiUrl}/deleteMessage?message_id=${fwData.result.message_id}`).catch(() => {});
                }
                return { valid: false, error: 'الرسالة لا تحتوي على ملف بيانات', notFound: false };
            }

            // حذف الرسالة المؤقتة
            fetch(`${this.apiUrl}/deleteMessage?message_id=${fwData.result.message_id}`).catch(() => {});

            const fileId = fwData.result.document.file_id;
            const pRes = await this.fetchWithRetry(`${this.apiUrl}/getFile?file_id=${fileId}`);

            let pData;
            try {
                pData = await pRes.json();
            } catch (e) {
                return { valid: false, error: 'فشل قراءة مسار ملف البيانات', notFound: false };
            }

            if (!pData.ok || !pData.result || !pData.result.file_path) {
                return { valid: false, error: 'لم يتم العثور على ملف البيانات', notFound: false };
            }

            const fileUrl = `${config.PROXY_URL}/telegram-file/${pData.result.file_path}`;
            const r = await this.fetchWithRetry(fileUrl);
            const jsonText = await r.text();

            let data;
            try {
                data = JSON.parse(jsonText);
            } catch (e) {
                return { valid: false, error: 'بيانات الحساب تالفة', notFound: false };
            }

            return { valid: true, data, error: null, notFound: false };
        } catch (error) {
            return { valid: false, error: 'خطأ في الاتصال: ' + error.message, notFound: false };
        }
    }

    // جلب بيانات عامة لمستخدم معين مع التحقق من توكن المشاركة
    async fetchPublicData(username, shareToken) {
        if (!username || !shareToken) return null;

        // 1. البحث عن syncCode من الفهرس
        const syncCode = await this.checkUsername(username);
        if (!syncCode) throw new Error('المستخدم غير موجود');

        // 2. جلب البيانات من Telegram
        const fwRes = await this.fetchWithRetry(`${this.apiUrl}/forwardMessage?message_id=${syncCode}`);
        const fwData = await fwRes.json();
        if (!fwData.ok || !fwData.result.document) throw new Error('بيانات المستخدم غير متاحة');

        // حذف الرسالة المؤقتة بسرعة
        fetch(`${this.apiUrl}/deleteMessage?message_id=${fwData.result.message_id}`).catch(e => console.warn(e));

        const fileId = fwData.result.document.file_id;
        const pRes = await this.fetchWithRetry(`${this.apiUrl}/getFile?file_id=${fileId}`);
        const pData = await pRes.json();
        const fileUrl = `${config.PROXY_URL}/telegram-file/${pData.result.file_path}`;

        const jsonText = await this.fetchWithRetry(fileUrl).then(r => r.text());
        let data;
        try {
            data = JSON.parse(jsonText);
        } catch (e) {
            throw new Error('بيانات تالفة');
        }

        // 3. التحقق من صحة التوكن
        let tokensRaw = data._shareTokens;
        let tokens = {};
        if (typeof tokensRaw === 'string') {
            try { tokens = JSON.parse(tokensRaw); } catch (e) { }
        } else if (typeof tokensRaw === 'object' && tokensRaw !== null) {
            tokens = tokensRaw;
        }

        if (!tokens[shareToken]) {
            throw new Error('الرابط غير صالح أو منتهي الصلاحية');
        }

        // 4. تنظيف البيانات الحساسة قبل إرجاعها
        const publicData = { ...data };
        if (publicData._profile) {
            delete publicData._profile.passwordHash;
        }
        delete publicData.cloud_password_hash;
        delete publicData.telegram_sync_code;

        // 5. إزالة القوائم نهائياً من الـ payload إذا كان التوكن يقتضي ذلك
        if (tokens[shareToken].nolists) {
            delete publicData.customTabs;
            Object.keys(publicData).forEach(k => {
                if (k.startsWith('customTabItems_') || k.startsWith('listPoster_') || k.startsWith('listSecondaryPoster_')) {
                    delete publicData[k];
                }
            });
        }

        return publicData;
    }

    // ========== عمليات الحساب ==========

    async register(username, password) {
        // التحقق من قوة كلمة المرور
        if (password.length < 6) throw new Error('كلمة المرور يجب أن تكون 6 أحرف على الأقل');
        if (!/\d/.test(password)) throw new Error('يجب أن تحتوي كلمة المرور على رقم واحد على الأقل');

        // تحقق مزدوج: تأكد أن الاسم لا يزال متاحاً (لم يسجل شخص آخر بنفس الاسم)
        const existingCode = await this.checkUsername(username);
        if (existingCode) {
            throw new Error('هذا الاسم تم حجزه! يرجى اختيار اسم آخر أو تسجيل الدخول.');
        }

        const passwordHash = await this.hashPassword(password);

        // 1. إنشاء الحساب (نسخة احتياطية أولية)
        const profileData = {
            _init: true,
            _profile: { username, passwordHash, createdAt: new Date().toISOString() },
            timestamp: new Date().toISOString()
        };

        const blob = new Blob([JSON.stringify(profileData)], { type: 'application/json' });
        const formData = new FormData();
        formData.append('document', blob, 'backup.json');
        formData.append('caption', `حساب: ${username}`);

        const res = await this.fetchWithRetry(`${this.apiUrl}/sendDocument`, { method: 'POST', body: formData });
        const result = await res.json();

        if (result.ok) {
            this.syncCode = result.result.message_id.toString();
            localStorage.setItem('telegram_sync_code', this.syncCode);
            localStorage.setItem('cloud_username', username);
            localStorage.setItem('cloud_password_hash', passwordHash);

            // 2. تحديث الفهرس العالمي
            await this.updateIndex(username, this.syncCode);

            // 3. مزامنة البيانات الفعلية فوراً
            await this.backup(true);
            return true;
        }
        throw new Error(result.description || 'فشل التسجيل');
    }

    async login(username, password, syncCode) {
        if (!password) throw new Error('يرجى إدخال كلمة المرور');
        if (!syncCode) throw new Error('لم يتم العثور على بيانات الحساب. يرجى المحاولة مرة أخرى.');

        const passwordHash = await this.hashPassword(password);

        // التحقق من صحة البيانات
        let verification = await this.verifyAccountData(syncCode);

        // إذا كان الـ syncCode غير صالح — نحاول الاسترداد التلقائي من رسائل القناة
        if (!verification.valid && verification.notFound) {
            console.warn(`syncCode ${syncCode} غير صالح — جاري محاولة الاسترداد التلقائي...`);
            if (typeof showToast === 'function') showToast('جاري البحث عن حسابك في السحابة...', 'info');

            const recoveredCode = await this.recoverSyncCode(username);

            if (recoveredCode) {
                // وُجد الـ backup — نعيد التحقق بالكود الجديد
                verification = await this.verifyAccountData(recoveredCode);
                if (verification.valid) {
                    syncCode = recoveredCode; // نستخدم الكود المُستعاد
                    console.log('✅ تم استعادة الحساب بنجاح!');
                }
            }
        }

        if (!verification.valid) {
            if (verification.notFound) {
                throw new Error(
                    'تعذر الوصول لبيانات الحساب. ' +
                    'يمكنك إنشاء حساب جديد بنفس الاسم.'
                );
            }
            throw new Error(verification.error || 'فشل جلب بيانات الحساب');
        }

        const data = verification.data;

        if (data._profile && data._profile.passwordHash === passwordHash) {
            this.syncCode = syncCode;
            localStorage.setItem('telegram_sync_code', syncCode);
            localStorage.setItem('cloud_username', username);
            localStorage.setItem('cloud_password_hash', passwordHash);

            // استعادة بيانات الحساب (صورة، الخ)
            if (data._profile.profileImage) {
                localStorage.setItem('cloud_profile_image', data._profile.profileImage);
            }

            // استعادة البيانات الأخرى بالكامل
            await this.restore();
            return true;
        } else {
            throw new Error('كلمة المرور غير صحيحة');
        }
    }

    logout() {
        localStorage.removeItem('telegram_sync_code');
        localStorage.removeItem('cloud_username');
        localStorage.removeItem('cloud_password_hash');
        this.syncCode = null;
    }

    // ========== الوظائف القديمة (Legacy) للتوافق ==========

    async toggleAuth() {
        if (this.isAuthenticated()) {
            if (await confirm('هل أنت متأكد من تسجيل الخروج من السحابة؟')) {
                this.logout();
                location.reload();
            }
        } else {
            if (typeof openLoginModal === 'function') openLoginModal();
        }
    }

    async backup(silent = false) {
        if (!this.isAuthenticated()) return;

        // قفل أمان لمنع البدء بحفظ جديد قبل اكتمال الحالي لضمان سلامة الفهرس
        if (this.isBackupInProgress) {
            console.warn('تجاهل الحفظ: هناك عملية حفظ سحابي قيد التنفيذ');
            return;
        }

        // حظر الحفظ إذا كنا في فترة الحظر بعد restore()
        if (Date.now() < this.restoreLockUntil) {
            console.log('backup() محجوب مؤقتاً بعد restore() لحماية البيانات');
            return;
        }

        try {
            this.isBackupInProgress = true;
            if (!silent && typeof showToast === 'function') showToast('جاري الحفظ سحابياً...', 'info');

            const data = {};
            // قائمة المفاتيح التي لا نحتاج لرفعها للسحاب لأنها (بيانات مؤقتة أو روابط صور يمكن جلبها لاحقاً)
            const exclude = [
                'movie_details_', 'series_details_', 'episode_details_', 'season_details_', 
                'person_details_', 'person_movie_details_', 'series_summary_', 
                'omdb_', 'omdb_v2_', 'cached_', 'search_results_',
                'telegram_sync_code', 'profile_data_changed', 'profile_last_type', 'profile_last_tab',
                'find_imdb_', 'person_series_details_', // بيانات TMDB الضخمة (الوصف والقصة)
                'google_access_token', 'google_token_expiration', 'gd_access_token', 'gd_backup_file_id', // بيانات جوجل المؤقتة
                'badges_last_check'
            ];

            let excludedCount = 0;
            let includedCount = 0;

            for (let i = 0; i < localStorage.length; i++) {
                const key = localStorage.key(i);
                const isExcluded = exclude.some(p => key.startsWith(p) || key.includes(p));
                
                if (!isExcluded) {
                    data[key] = localStorage.getItem(key);
                    includedCount++;
                } else {
                    excludedCount++;
                }
            }

            console.log(`📦 [ملخص التخزين] تم تضمين ${includedCount} مفتاح، واستبعاد ${excludedCount} مفتاح بيانات مؤقتة.`);
            
            const cloudUsername = localStorage.getItem('cloud_username');
            if (!cloudUsername || cloudUsername === 'Unknown') {
                console.warn('تخطي الحفظ: جلسة غير صالحة ولا يوجد اسم مستخدم.');
                if (!silent) await alert('لا يمكن الحفظ لأن اسم المستخدم غير موجود.');
                return;
            }

            const cloudPasswordHash = localStorage.getItem('cloud_password_hash');
            if (!cloudPasswordHash) {
                console.warn('تخطي الحفظ: لا يوجد hash لكلمة المرور — الجلسة غير مكتملة.');
                return;
            }

            // [الأمان] التحقق من وجود بيانات أساسية قبل الحفظ لتجنب رفع مستند فارغ
            const dataKeys = Object.keys(data).filter(k => 
                !['theme', 'animationsEnabled', 'personalRatingScale', 'cloud_username', 'cloud_password_hash', 'cloud_profile_image'].includes(k)
            );
            
            if (dataKeys.length === 0) {
                if (!silent) await alert('لا توجد بيانات (قوائم أو تفضيلات) كافية للحفظ، تم إلغاء العملية.');
                return;
            }

            // إضافة بيانات البروفايل للنسخة سحابياً
            data._profile = {
                username: cloudUsername,
                passwordHash: cloudPasswordHash,
                profileImage: localStorage.getItem('cloud_profile_image') || '',
                updatedAt: new Date().toISOString()
            };

            const jsonString = JSON.stringify(data, null, 2);

            // تحقق من حجم البيانات لتجنب رفع مسودات تالفة
            if (jsonString.length < 50) {
                throw new Error('البيانات تالفة أو صغيرة جداً، لم يتم الحفظ لتجنب فقدان البيانات.');
            }

            const blob = new Blob([jsonString], { type: 'application/json' });
            const formData = new FormData();
            formData.append('document', blob, `backup_${data._profile.username}_${Date.now()}.json`);
            formData.append('caption', `حساب: ${data._profile.username}\nالتاريخ: ${new Date().toLocaleString()}`);

            const response = await this.fetchWithRetry(`${this.apiUrl}/sendDocument`, { method: 'POST', body: formData });
            const result = await response.json();

            if (result.ok) {
                const newSyncCode = result.result.message_id.toString();
                
                // [مرحلة 1] تحديث الفهرس أولاً (وتحديد ما إذا كانت هناك نسخة قديمة جداً للحذف)
                try {
                    const toDeleteId = await this.updateIndex(data._profile.username, newSyncCode);
                    
                    // [مرحلة 2] الفهرس تحدّث بنجاح — الآن نُحدّث syncCode المحلي
                    this.syncCode = newSyncCode;
                    localStorage.setItem('telegram_sync_code', newSyncCode);

                    // [مرحلة 3] حذف النسخة القديمة "الثالثة" فقط
                    if (toDeleteId) {
                        console.log(`🗑️ تنظيف نسخة قديمة جداً من القناة: ${toDeleteId}`);
                        fetch(`${this.apiUrl}/deleteMessage?message_id=${toDeleteId}`).catch(e => console.warn('تنظيف التخزين فشل:', e));
                    }

                    if (!silent && typeof showToast === 'function') {
                        showToast('تم الحفظ بنجاح!', 'success');
                    }
                } catch (indexError) {
                    console.error('Index update FAILED — rolling back, keeping old backup safe:', indexError);
                    fetch(`${this.apiUrl}/deleteMessage?message_id=${newSyncCode}`).catch(() => {});
                    if (!silent) await alert('فشل تحديث مرجع الحساب. تم الإلغاء لحماية بياناتك.');
                }
            } else {
                throw new Error(result.description || 'فشل أثناء الإرسال لخادم تليجرام');
            }
        } catch (error) {
            console.error('Backup error:', error);
            if (!silent) await alert('فشل الحفظ: ' + error.message);
        } finally {
            this.isBackupInProgress = false;
        }
    }

    async restore() {
        if (!this.isAuthenticated()) return;
        try {
            if (typeof showToast === 'function') showToast('جاري جلب البيانات...', 'info');

            const fwRes = await this.fetchWithRetry(`${this.apiUrl}/forwardMessage?message_id=${this.syncCode}`);
            const fwData = await fwRes.json();

            if (!fwData.ok) {
                const errMsg = fwData.description || 'فشل استعادة البيانات';
                console.error('Restore forward failed:', errMsg);
                if (typeof showToast === 'function') showToast('فشل استعادة البيانات: ' + errMsg, 'error');
                return;
            }

            if (!fwData.result || !fwData.result.document) {
                console.error('Restore: الرسالة لا تحتوي على ملف');
                if (typeof showToast === 'function') showToast('البيانات السحابية لا تحتوي على نسخة احتياطية صالحة', 'error');
                // حذف الرسالة المؤقتة إن وُجدت
                if (fwData.result && fwData.result.message_id) {
                    fetch(`${this.apiUrl}/deleteMessage?message_id=${fwData.result.message_id}`).catch(() => {});
                }
                return;
            }

            fetch(`${this.apiUrl}/deleteMessage?message_id=${fwData.result.message_id}`).catch(() => {});

            const fileId = fwData.result.document.file_id;
            const pRes = await this.fetchWithRetry(`${this.apiUrl}/getFile?file_id=${fileId}`);
            const pData = await pRes.json();

            if (!pData.ok || !pData.result || !pData.result.file_path) {
                console.error('Restore: فشل الحصول على مسار الملف');
                if (typeof showToast === 'function') showToast('فشل تحميل ملف البيانات', 'error');
                return;
            }

            const fileUrl = `${config.PROXY_URL}/telegram-file/${pData.result.file_path}`;

            const r = await this.fetchWithRetry(fileUrl);
            const jsonText = await r.text();

            let data;
            try {
                data = JSON.parse(jsonText);
            } catch (parseErr) {
                console.error('Restore: فشل تحليل البيانات', parseErr);
                if (typeof showToast === 'function') showToast('البيانات السحابية تالفة', 'error');
                return;
            }

            // تطبيق البيانات (ما عدا بيانات البروفايل لأنها وُجدت مسبقاً في الدخول)
            Object.keys(data).forEach(key => {
                if (key !== '_profile' && key !== 'telegram_sync_code') {
                    localStorage.setItem(key, data[key]);
                }
            });

            if (typeof showToast === 'function') showToast('تمت المزامنة بنجاح!', 'success');
            setTimeout(() => location.reload(), 1000);
        } catch (error) {
            console.error('Restore error:', error);
            if (typeof showToast === 'function') showToast('فشل الاستعادة: ' + error.message, 'error');
        }
    }
}

window.telegramBackup = new TelegramBackup();

