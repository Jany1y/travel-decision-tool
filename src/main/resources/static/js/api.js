/* ==========================================================================
   api.js —— 统一接口封装（所有页面共用）
   约定：
     1) 同源 fetch，credentials: same-origin，自动携带 JSESSIONID；
     2) 后端统一返回 { code, message, data }，本文件负责解包：成功返回 data，
        失败抛出 Error(中文提示)，页面只需 try/catch；
     3) HTTP 401 统一跳转 login.html（登录页自身除外，由页面自行处理错误提示）。
   ========================================================================== */

const API = {
    /**
     * 发起请求
     * @param {string} method HTTP 方法
     * @param {string} url    接口地址
     * @param {*}      body   请求体（对象会被 JSON 序列化；undefined 表示不带请求体）
     */
    async request(method, url, body) {
        const options = { method: method, credentials: 'same-origin', headers: {} };
        if (body !== undefined) {
            options.headers['Content-Type'] = 'application/json';
            options.body = JSON.stringify(body);
        }

        let resp;
        try {
            resp = await fetch(url, options);
        } catch (e) {
            // 网络层失败（服务未启动、断网等）
            const netErr = new Error('网络异常，请确认服务已启动后重试');
            netErr.code = -1;
            throw netErr;
        }

        // 解析 JSON（后端异常时也可能返回非 JSON，例如容器错误页）
        let payload = null;
        try {
            payload = await resp.json();
        } catch (e) {
            payload = null;
        }

        // 未登录：跳转登录页（登录页自身不跳，让它显示错误信息）
        if (resp.status === 401) {
            if (!/login\.html$/.test(location.pathname)) {
                location.href = 'login.html';
            }
            const authErr = new Error((payload && payload.message) || '请先登录');
            authErr.status = 401;
            authErr.code = payload ? payload.code : 1001;
            throw authErr;
        }

        // 业务失败或 HTTP 失败：抛出中文提示，供页面展示；附带 status / code 方便页面做差异化提示
        if (!resp.ok || !payload || payload.code !== 0) {
            const err = new Error((payload && payload.message) || ('请求失败（HTTP ' + resp.status + '）'));
            err.status = resp.status;
            err.code = payload ? payload.code : undefined;
            throw err;
        }
        return payload.data;
    },

    get(url) {
        return this.request('GET', url);
    },

    post(url, body) {
        return this.request('POST', url, body);
    },

    patch(url, body) {
        return this.request('PATCH', url, body);
    },

    delete(url) {
        return this.request('DELETE', url);
    }
};

/**
 * 轻提示：顶部浮现 2.6 秒后自动消失
 * @param {string} message 文案
 * @param {'info'|'success'|'error'} type 类型
 */
function showToast(message, type) {
    let box = document.getElementById('toast');
    if (!box) {
        box = document.createElement('div');
        box.id = 'toast';
        document.body.appendChild(box);
    }
    box.textContent = message;
    box.className = 'toast show' + (type ? ' ' + type : '');
    clearTimeout(showToast._timer);
    showToast._timer = setTimeout(function () {
        box.classList.remove('show');
    }, 2600);
}
