/* ==========================================================================
   app.js —— 页面公共逻辑（非登录页共用）
   initPage({ active, requiredRole })：
     1) 调 /api/auth/me 取当前用户；未登录跳 login.html；
     2) 角色守卫：requiredRole = 'user' 时管理员会被送到 admin.html，
        'admin' 时普通用户会被送到 compare.html；
     3) 渲染顶部导航（按角色显示不同菜单）与当前用户名；
     4) 绑定「退出」按钮：调 /api/auth/logout 后回登录页。
   ========================================================================== */

async function initPage(options) {
    const opts = options || {};
    const active = opts.active || '';
    const requiredRole = opts.requiredRole || 'any';

    let me;
    try {
        me = await API.get('/api/auth/me');
    } catch (e) {
        location.href = 'login.html';
        return null;
    }

    // 角色守卫：不同角色进入各自可见的首页
    if (requiredRole !== 'any' && me.role !== requiredRole) {
        location.href = me.role === 'admin' ? 'admin.html' : 'compare.html';
        return null;
    }

    const isAdmin = me.role === 'admin';

    // 顶部导航：管理员只显示「管理员后台」，普通用户显示「方案比选 / 我的行程」
    const nav = document.getElementById('nav');
    if (nav) {
        const links = isAdmin
            ? [{ href: 'admin.html', text: '管理员后台', key: 'admin' }]
            : [
                { href: 'compare.html', text: '方案比选', key: 'compare' },
                { href: 'trips.html', text: '我的行程', key: 'trips' }
            ];
        nav.innerHTML = '';
        links.forEach(function (link) {
            const a = document.createElement('a');
            a.href = link.href;
            a.textContent = link.text;
            if (link.key === active) {
                a.className = 'active';
            }
            nav.appendChild(a);
        });
    }

    // 当前用户（用 textContent，避免 XSS）
    const userEl = document.getElementById('currentUser');
    if (userEl) {
        userEl.textContent = me.username + (isAdmin ? '（管理员）' : '');
    }

    // 退出登录
    const logoutBtn = document.getElementById('logoutBtn');
    if (logoutBtn) {
        logoutBtn.addEventListener('click', async function () {
            try {
                await API.post('/api/auth/logout');
            } catch (e) {
                // 会话可能已过期，忽略错误直接回登录页
            }
            location.href = 'login.html';
        });
    }

    return me;
}

/* ==========================================================================
   以下为业务页公共工具函数（compare / trips / admin 共用）
   ========================================================================== */

/** HTML 转义：拼 innerHTML 时防止 XSS（地名、Agent 文案、留言都来自外部或用户输入） */
function esc(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, function (c) {
        return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
}

/** 秒 → 中文时长，如 5100 → "1 小时 25 分钟"、420 → "7 分钟" */
function fmtDuration(seconds) {
    if (seconds == null) {
        return '—';
    }
    const s = Number(seconds);
    if (s < 60) {
        return s + ' 秒';
    }
    const h = Math.floor(s / 3600);
    const m = Math.round((s % 3600) / 60);
    if (h > 0) {
        return m > 0 ? h + ' 小时 ' + m + ' 分钟' : h + ' 小时';
    }
    return m + ' 分钟';
}

/** 米 → 友好距离，如 46865 → "46.9 km"、850 → "850 m" */
function fmtDistance(meters) {
    if (meters == null) {
        return '—';
    }
    const m = Number(meters);
    return m >= 1000 ? (m / 1000).toFixed(1) + ' km' : m + ' m';
}

/** ISO 时间字符串 → "yyyy-MM-dd HH:mm"（后端返回 2026-12-23T09:00:00 形式） */
function fmtDateTime(value) {
    if (!value) {
        return '—';
    }
    return String(value).replace('T', ' ').slice(0, 16);
}

/** 出行方式中文名 */
const MODE_LABELS = { transit: '公交/地铁', driving: '驾车', riding: '骑行', walking: '步行' };

function modeLabel(mode) {
    return MODE_LABELS[mode] || mode || '—';
}

/** 方式徽标样式 */
function modeBadgeClass(mode) {
    return { transit: 'badge-blue', driving: 'badge-amber', riding: 'badge-green', walking: '' }[mode] || '';
}

/** 行程状态中文名 */
const STATUS_LABELS = { planned: '待出行', completed: '已完成', cancelled: '已取消' };

function statusLabel(status) {
    return STATUS_LABELS[status] || status || '—';
}

/** 状态徽标样式 */
function statusBadgeClass(status) {
    return { planned: 'badge-amber', completed: 'badge-green', cancelled: 'badge-red' }[status] || '';
}

/** 天气快照 → 文案（缺失字段用「—」） */
function weatherText(weather) {
    if (!weather) {
        return '天气暂缺';
    }
    const parts = [];
    if (weather.weather) {
        parts.push(weather.weather);
    }
    if (weather.temperature != null) {
        parts.push(Number(weather.temperature).toFixed(0) + '℃');
    }
    if (weather.rainProb != null) {
        parts.push('降水概率 ' + weather.rainProb + '%');
    }
    return parts.length ? parts.join(' · ') : '天气暂缺';
}

/** 评分 → 星级字符串，如 4 → "★★★★☆" */
function starString(rating) {
    const r = Math.max(0, Math.min(5, Number(rating) || 0));
    return '★'.repeat(r) + '☆'.repeat(5 - r);
}

/** 当前时间的 datetime-local 字符串（用于 input 的 min） */
function nowLocalInput() {
    const d = new Date();
    const pad = function (n) { return String(n).padStart(2, '0'); };
    return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate())
        + 'T' + pad(d.getHours()) + ':' + pad(d.getMinutes());
}

/** 默认出发时间：明天 09:00（datetime-local 格式） */
function defaultDepartTime() {
    const d = new Date();
    d.setDate(d.getDate() + 1);
    d.setHours(9, 0, 0, 0);
    const pad = function (n) { return String(n).padStart(2, '0'); };
    return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate())
        + 'T' + pad(d.getHours()) + ':' + pad(d.getMinutes());
}

/** 按钮忙态切换：disabled + 文案，返回恢复函数 */
function setButtonBusy(btn, busyText) {
    if (!btn) {
        return function () {};
    }
    const original = btn.textContent;
    btn.disabled = true;
    btn.innerHTML = '<span class="spinner"></span>' + esc(busyText);
    return function () {
        btn.disabled = false;
        btn.textContent = original;
    };
}
