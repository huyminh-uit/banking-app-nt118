/**
 * So khớp khuôn mặt phía server (face-api, model nằm sẵn trong thư viện, chạy bằng TensorFlow WASM, không cần GPU).
 * - descriptor(jpegBuffer): vector 128 số của khuôn mặt rõ nhất trong ảnh (null nếu không thấy mặt)
 * - distance(a, b): khoảng cách Euclid, càng nhỏ càng giống. < MATCH_THRESHOLD coi là cùng người.
 */
const path = require('path');
const jpeg = require('jpeg-js');

const MATCH_THRESHOLD = 0.5;
let ready = null;
let faceapi = null;
let tf = null;

/**
 * Nạp TensorFlow (bản WASM) và 3 model: tìm khuôn mặt, tìm 68 điểm mốc, tính vector nhận dạng. Mất vài giây nên
 * server.js gọi sẵn lúc khởi động.
 * ready giữ Promise của lần nạp đầu: nhiều request tới cùng lúc vẫn chỉ nạp 1 lần và cùng chờ 1 kết quả. Nạp lỗi thì
 * xoá ready để lần sau thử lại.
 */
function init() {
    if (!ready) {
        ready = (async () => {
            tf = require('@tensorflow/tfjs');
            const wasm = require('@tensorflow/tfjs-backend-wasm');
            const dir = path.dirname(require.resolve('@tensorflow/tfjs-backend-wasm/package.json')) + '/dist/';
            wasm.setWasmPaths(dir);
            await tf.setBackend('wasm');
            await tf.ready();
            faceapi = require('@vladmandic/face-api/dist/face-api.node-wasm.js');
            const models = path.join(path.dirname(require.resolve('@vladmandic/face-api/package.json')), 'model');
            await faceapi.nets.ssdMobilenetv1.loadFromDisk(models);
            await faceapi.nets.faceLandmark68Net.loadFromDisk(models);
            await faceapi.nets.faceRecognitionNet.loadFromDisk(models);
        })().catch((e) => {
            ready = null;
            throw e;
        });
    }
    return ready;
}

/** Đổi ảnh JPEG thành tensor [cao, rộng, 3]. */
function toTensor(buf) {
    const img = jpeg.decode(buf, { useTArray: true, formatAsRGBA: false, maxMemoryUsageInMB: 256 });
    return tf.tensor3d(img.data, [img.height, img.width, 3], 'int32');
}

/**
 * Tìm khuôn mặt rõ nhất trong ảnh JPEG và trả về vector 128 số của nó, hoặc null nếu không thấy mặt nào (độ tin cậy
 * dưới 0,5). Tensor phải dispose() sau khi dùng, không thì rò bộ nhớ theo từng ảnh.
 */
async function descriptor(buf) {
    await init();
    const t = toTensor(buf);
    try {
        const r = await faceapi.detectSingleFace(t, new faceapi.SsdMobilenetv1Options({ minConfidence: 0.5 }))
            .withFaceLandmarks().withFaceDescriptor();
        return r ? Array.from(r.descriptor) : null;
    } finally {
        t.dispose();
    }
}

/**
 * Khoảng cách Euclid giữa 2 vector khuôn mặt: căn của tổng bình phương hiệu từng phần tử. Cùng 1 người thường ra dưới
 * 0,5; 2 người khác nhau thường trên 0,6.
 */
function distance(a, b) {
    let s = 0;
    for (let i = 0; i < a.length; i++) s += (a[i] - b[i]) ** 2;
    return Math.sqrt(s);
}

module.exports = { init, descriptor, distance, MATCH_THRESHOLD };
