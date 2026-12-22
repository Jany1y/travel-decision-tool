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
