/**
 * Gọi mô hình ngôn ngữ cho Trợ lý AI. Có OPENROUTER_API_KEY thì dùng OpenRouter (đổi model bằng OPENROUTER_MODEL),
 * không thì dùng GEMINI_API_KEY; thiếu cả hai hoặc gọi lỗi thì trả null để nơi gọi tự trả lời theo quy tắc.
 * OPENROUTER_MODEL nhận 1 model, hoặc nhiều model cách nhau bằng dấu phẩy theo thứ tự ưu tiên (xem openrouter()).
 * Khoá API chỉ nằm trong .env trên máy chủ, app không bao giờ gọi thẳng nhà cung cấp.
 */
const TIMEOUT_MS = 20000;

/** Đang dùng nhà cung cấp nào: openrouter, gemini, hoặc null nếu chưa cấu hình khoá nào. */
function provider() {
    if (process.env.OPENROUTER_API_KEY) return 'openrouter';
    if (process.env.GEMINI_API_KEY) return 'gemini';
    return null;
}

/**
 * Gọi HTTP tới nhà cung cấp với giới hạn 20 giây. Mọi kiểu thất bại (quá giờ, mất mạng, HTTP lỗi, hết lượt miễn phí)
 * đều chỉ ghi log và trả null chứ không ném lỗi: trợ lý AI là tính năng phụ, hỏng thì chuyển sang trả lời theo quy
 * tắc chứ không được làm lỗi request của khách.
 */
async function post(url, headers, body) {
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), TIMEOUT_MS);
    try {
        const r = await fetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json', ...headers }, signal: ctrl.signal, body: JSON.stringify(body) });
        if (!r.ok) {
            console.error(`LLM trả lỗi HTTP ${r.status}: ${(await r.text().catch(() => '')).slice(0, 200)}`);
            return null;
        }
        return await r.json();
    } catch (e) {
        console.error('Không gọi được LLM:', e.name === 'AbortError' ? 'quá thời gian chờ' : e.message);
        return null;
    } finally {
        clearTimeout(timer);
    }
}

/** Danh sách model lấy từ OPENROUTER_MODEL, bỏ khoảng trắng và phần tử rỗng. Không đặt thì dùng openrouter/free. */
function models() {
    const list = String(process.env.OPENROUTER_MODEL || '').split(',').map((s) => s.trim()).filter(Boolean);
    return list.length ? list : ['openrouter/free'];
}

/**
 * messages: [{ role: 'user' | 'assistant', content }]
 * Model miễn phí hay bị nhà cung cấp chặn tạm (HTTP 429 "rate-limited upstream") dù mình chưa hết lượt, nên cho phép
 * khai nhiều model: gửi cả danh sách trong trường models, OpenRouter thử lần lượt từ trên xuống và model đầu tiên
 * trả lời được sẽ trả lời. Chỉ có 1 model thì gửi trường model như bình thường.
 */
async function openrouter(system, messages) {
    const base = process.env.OPENROUTER_BASE_URL || 'https://openrouter.ai/api/v1';
    const list = models();
    const j = await post(`${base}/chat/completions`, { Authorization: 'Bearer ' + process.env.OPENROUTER_API_KEY, 'X-Title': 'Banking App NT118' }, {
        ...(list.length > 1 ? { models: list } : { model: list[0] }),
        messages: [{ role: 'system', content: system }, ...messages],
        temperature: 0.3, max_tokens: 700
    });
    const text = j && j.choices && j.choices[0] && j.choices[0].message && j.choices[0].message.content;
    return typeof text === 'string' && text.trim() ? text.trim() : null;
}

/**
 * Gọi Gemini. Định dạng khác OpenRouter: vai "assistant" phải đổi thành "model", lời nhắc hệ thống để ở trường riêng,
 * và câu trả lời nằm trong candidates[0].content.parts.
 */
async function gemini(system, messages) {
    const model = process.env.GEMINI_MODEL || 'gemini-2.0-flash';
    const j = await post(`https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${process.env.GEMINI_API_KEY}`, {}, {
        systemInstruction: { parts: [{ text: system }] },
        contents: messages.map((m) => ({ role: m.role === 'assistant' ? 'model' : 'user', parts: [{ text: m.content }] })),
        generationConfig: { temperature: 0.3, maxOutputTokens: 700 }
    });
    const parts = j && j.candidates && j.candidates[0] && j.candidates[0].content && j.candidates[0].content.parts;
    const text = Array.isArray(parts) ? parts.map((p) => p.text || '').join('') : '';
    return text.trim() || null;
}

/** Trả về { text, source } hoặc null nếu không có khoá / gọi lỗi. */
async function chat(system, messages) {
    const p = provider();
    if (!p) return null;
    const text = p === 'openrouter' ? await openrouter(system, messages) : await gemini(system, messages);
    return text ? { text, source: p } : null;
}

module.exports = { chat, provider };
