package lk.medichannel;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

record Ticket(String token, Instant expiry) {}

@Component
class Live extends TextWebSocketHandler {

  final Tokens tokens;
  final Identity identity;
  final Clinic clinic;
  final ObjectMapper json;
  final Map<String, Ticket> tickets = new ConcurrentHashMap<>();
  final Set<WebSocketSession> sockets = ConcurrentHashMap.newKeySet();
  final Map<String, String> signed = new ConcurrentHashMap<>();

  Live(Tokens tokens, Identity identity, Clinic clinic, ObjectMapper json) {
    this.tokens = tokens;
    this.identity = identity;
    this.clinic = clinic;
    this.json = json;
  }

  String ticket(String token) {
    tickets.values().removeIf(t -> t.expiry().isBefore(Instant.now()));
    String key = UUID.randomUUID().toString();
    tickets.put(key, new Ticket(token, Instant.now().plusSeconds(30)));
    return key;
  }

  public void afterConnectionEstablished(WebSocketSession s) {
    s.setTextMessageSizeLimit(8192);
    sockets.add(s);
  }

  public void afterConnectionClosed(WebSocketSession s, CloseStatus status) {
    sockets.remove(s);
    signed.remove(s.getId());
  }

  void send(WebSocketSession s, Object data) {
    try {
      synchronized (s) {
        if (s.isOpen()) s.sendMessage(
          new TextMessage(json.writeValueAsString(data))
        );
      }
    } catch (Exception e) {
      sockets.remove(s);
      signed.remove(s.getId());
    }
  }

  protected void handleTextMessage(
    WebSocketSession s,
    TextMessage msg
  ) throws Exception {
    try {
      var m = json.readTree(msg.getPayload());
      String op = m.path("op").asText();
      if (op.equals("auth")) {
        var t = tickets.remove(m.path("ticket").asText());
        if (
          t == null || t.expiry().isBefore(Instant.now())
        ) throw Fault.denied();
        Actor a = tokens.read(t.token());
        identity.requireActive(a);
        if (a.temporary()) throw Fault.denied();
        signed.put(s.getId(), t.token());
        send(s, Map.of("kind", "ready"));
        return;
      }
      String token = signed.get(s.getId());
      if (token == null) throw Fault.denied();
      Actor a = tokens.read(token);
      identity.requireActive(a);
      if (!List.of("chat", "typing").contains(op)) throw Fault.invalid(
        "Unknown message"
      );
      clinic.message(
        a,
        m.path("appointment").asLong(),
        m.path("text").asText(),
        op.equals("typing")
      );
    } catch (Fault f) {
      send(s, Map.of("kind", "error", "message", f.getMessage()));
      if (f.status == 401) s.close(CloseStatus.POLICY_VIOLATION);
    } catch (Exception e) {
      send(s, Map.of("kind", "error", "message", "Invalid message"));
    }
  }

  @TransactionalEventListener
  void change(Change ch) {
    for (var s : sockets) {
      if (ch.recipient() == null) {
        send(s, Map.of("kind", ch.kind()));
        continue;
      }
      String token = signed.get(s.getId());
      if (token != null) try {
        var a = tokens.read(token);
        identity.requireActive(a);
        if (a.id() == ch.recipient() && !a.temporary()) send(s, ch);
      } catch (Fault f) {
        signed.remove(s.getId());
        send(s, Map.of("kind", "expired"));
      }
    }
  }
}

@Configuration
@EnableWebSocket
class SocketConfig implements WebSocketConfigurer {

  final Live live;

  SocketConfig(Live live) {
    this.live = live;
  }

  public void registerWebSocketHandlers(WebSocketHandlerRegistry reg) {
    String origin = System.getenv("FRONTEND_URL");
    if (origin == null || origin.isBlank()) {
      origin = System.getProperty("FRONTEND_URL");
    }
    if (origin == null || origin.isBlank()) {
      origin = "http://localhost:3000";
    }
    reg
      .addHandler(live, "/live")
      .setAllowedOrigins(origin);
  }
}
