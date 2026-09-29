import sys

with open("/opt/matrix/gemini-bot/index.js", "r", encoding="utf-8") as f:
    content = f.read()

func_code = """
async function answerChatQuery({ roomId, roomName, context = '', history = [], query }) {
  if (!query) {
    return { ok: false, error: 'Falta la consulta (query).' };
  }

  // If no summary/context provided, fetch room messages directly so questions can be answered regardless of time/era
  if (!context && roomId) {
    try {
      const msgs = await getRoomMessages(roomId, 150);
      if (msgs && msgs.length > 0) {
        context = msgs.join('\\n');
      }
    } catch (e) {
      console.warn('[Gemini HTTP] Could not load room messages for query:', e.message);
    }
  }

  let prompt = `Actúa como un asistente personal analítico, servicial y directo.
Estás asistiendo al usuario en el chat "${roomName || 'este chat'}".
El usuario te hace una consulta sobre la conversación, mensajes de cualquier época o el resumen previo.

`;

  if (context && context.trim()) {
    prompt += `--- Contexto / Mensajes del chat ---\\n${context.trim()}\\n------------------------------------\\n\\n`;
  }

  if (history && Array.isArray(history) && history.length > 0) {
    prompt += `--- Historial de conversación reciente con el asistente ---\\n`;
    for (const msg of history) {
      const roleName = msg.role === 'user' ? 'Usuario' : 'Asistente';
      prompt += `${roleName}: ${msg.content || msg.text || ''}\\n`;
    }
    prompt += `-----------------------------------------------------------\\n\\n`;
  }

  prompt += `Pregunta del usuario:\\n${query}\\n\\nResponde en español de forma concisa, clara y enfocada en lo que el usuario preguntó:`;

  console.log(`[Gemini HTTP] Answering chat query for room "${roomName || roomId}": "${query.substring(0, 50)}"...`);
  const reply = await askGemini(prompt);
  return {
    ok: true,
    reply,
    source: config.last_success_source || 'auto',
    cookie_status: config.cookie_status
  };
}
"""

# Replace old answerChatQuery with improved one
import re
pattern = r"async function answerChatQuery[\s\S]*?return\s*\{[\s\S]*?\};\s*\}"
content = re.sub(pattern, func_code.strip(), content)

with open("/opt/matrix/gemini-bot/index.js", "w", encoding="utf-8") as f:
    f.write(content)
print("SUCCESS: answerChatQuery updated with room history fetch")
