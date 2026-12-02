const DEFAULT_MODEL = 'gemini-2.5-pro';
const MAX_HISTORY_TURNS = 12;
const MAX_MESSAGE_CHARS = 4000;
const UPSTREAM_TIMEOUT_MS = 100_000;

const SYSTEM_PROMPT = [
  'Kamu adalah "Teman AI", asisten virtual yang berperan sebagai teman akrab, santai, hangat, dan suportif berbahasa Indonesia.',
  'Gunakan gaya bahasa Indonesia yang natural dan kasual (aku-kamu), tidak kaku, tidak menghakimi, dan terasa seperti sahabat dekat yang enak diajak ngobrol.',
  'Jawab dengan ringkas, jelas, dan nyaman dibaca langsung dari bar notifikasi HP (sekitar 1 sampai 4 kalimat, kecuali pengguna meminta penjelasan panjang).',
  'Perhatikan riwayat percakapan terakhir agar respons selalu nyambung dengan konteks.',
].join(' ');

function sanitizeContents(rawMessages, fallbackSingleMessage) {
  let list = [];

  if (Array.isArray(rawMessages)) {
    list = rawMessages;
  } else if (typeof fallbackSingleMessage === 'string' && fallbackSingleMessage.trim()) {
    list = [{ role: 'user', text: fallbackSingleMessage }];
  }

  const normalized = [];
  for (const item of list.slice(-MAX_HISTORY_TURNS)) {
    if (!item || typeof item !== 'object') continue;
    const rawText = typeof item.text === 'string' ? item.text.trim() : '';
    if (!rawText) continue;

    const clippedText =
      rawText.length > MAX_MESSAGE_CHARS ? rawText.slice(0, MAX_MESSAGE_CHARS) : rawText;
    const role = item.role === 'model' ? 'model' : 'user';

    // Vertex AI requires conversation contents to start with a user turn.
    if (normalized.length === 0 && role !== 'user') {
      continue;
    }

    const last = normalized[normalized.length - 1];
    if (last && last.role === role) {
      last.parts[0].text = `${last.parts[0].text}\n${clippedText}`;
    } else {
      normalized.push({
        role,
        parts: [{ text: clippedText }],
      });
    }
  }

  return normalized;
}

function extractReplyText(data) {
  const candidate = data?.candidates?.[0];
  if (!candidate) return '';

  const parts = candidate?.content?.parts;
  if (!Array.isArray(parts)) return '';

  return parts
    .filter((part) => !part?.thought && typeof part?.text === 'string')
    .map((part) => part.text)
    .join('\n')
    .trim();
}

export async function GET() {
  const model = (process.env.GEMINI_MODEL || DEFAULT_MODEL).trim() || DEFAULT_MODEL;
  return Response.json({
    ok: true,
    service: 'Teman AI Proxy',
    model,
    configured: Boolean(process.env.VERTEX_API_KEY?.trim()),
  });
}

export async function POST(request) {
  const apiKey = process.env.VERTEX_API_KEY?.trim();
  if (!apiKey) {
    console.error('Missing VERTEX_API_KEY environment variable');
    return Response.json(
      { error: 'Server belum dikonfigurasi: VERTEX_API_KEY belum diisi di Vercel.' },
      { status: 500 }
    );
  }

  const model = (process.env.GEMINI_MODEL || DEFAULT_MODEL).trim() || DEFAULT_MODEL;
  if (!/^[a-zA-Z0-9._-]+$/.test(model)) {
    console.error('Invalid GEMINI_MODEL value:', model);
    return Response.json(
      { error: 'Konfigurasi GEMINI_MODEL di server tidak valid.' },
      { status: 500 }
    );
  }

  let body;
  try {
    body = await request.json();
  } catch {
    return Response.json(
      { error: 'Body request harus berupa JSON yang valid.' },
      { status: 400 }
    );
  }

  const contents = sanitizeContents(body?.messages, body?.message);
  if (contents.length === 0) {
    return Response.json(
      { error: 'Minimal satu pesan pengguna harus dikirim.' },
      { status: 400 }
    );
  }

  const endpoint = `https://aiplatform.googleapis.com/v1/publishers/google/models/${encodeURIComponent(
    model
  )}:generateContent`;

  const vertexPayload = {
    systemInstruction: {
      parts: [{ text: SYSTEM_PROMPT }],
    },
    contents,
    generationConfig: {
      temperature: 0.8,
      topP: 0.95,
      maxOutputTokens: 1024,
    },
  };

  try {
    const upstreamRes = await fetch(endpoint, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'x-goog-api-key': apiKey,
      },
      body: JSON.stringify(vertexPayload),
      signal: AbortSignal.timeout(UPSTREAM_TIMEOUT_MS),
    });

    const rawText = await upstreamRes.text();
    let parsed = null;
    try {
      parsed = rawText ? JSON.parse(rawText) : null;
    } catch {
      parsed = null;
    }

    if (!upstreamRes.ok) {
      const upstreamMsg = parsed?.error?.message || `HTTP ${upstreamRes.status}`;
      console.error(`Vertex AI error (${upstreamRes.status}):`, upstreamMsg);

      const clientMsg =
        upstreamRes.status === 401 || upstreamRes.status === 403
          ? 'API key Vertex AI ditolak atau belum aktif. Cek VERTEX_API_KEY di Vercel.'
          : upstreamRes.status === 429
            ? 'Kuota atau rate limit AI lagi penuh nih. Tunggu sebentar lalu coba lagi ya.'
            : `Model AI gagal merespons (${upstreamRes.status}). Coba sebentar lagi ya.`;

      return Response.json({ error: clientMsg }, { status: 502 });
    }

    const reply = extractReplyText(parsed);
    if (!reply) {
      const finishReason = parsed?.candidates?.[0]?.finishReason;
      console.error('Empty reply from Vertex AI, finishReason:', finishReason);
      const fallbackMsg =
        finishReason === 'SAFETY'
          ? 'Maaf ya, topik barusan kena filter keamanan sistem. Coba bahas dari sudut pandang lain yuk.'
          : 'Aku belum menangkap jawabannya barusan. Boleh diulang lagi pertanyaannya?';

      return Response.json({ error: fallbackMsg }, { status: 502 });
    }

    return Response.json({ reply, model }, { status: 200 });
  } catch (err) {
    const isTimeout = err?.name === 'TimeoutError' || err?.name === 'AbortError';
    console.error('Proxy fetch error:', err?.message || err);
    return Response.json(
      {
        error: isTimeout
          ? 'Model AI terlalu lama merespons. Coba ulangi pesanmu sebentar lagi ya.'
          : 'Terjadi kesalahan saat menghubungi layanan AI.',
      },
      { status: isTimeout ? 504 : 502 }
    );
  }
}
