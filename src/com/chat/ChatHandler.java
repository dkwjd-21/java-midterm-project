package com.chat;
import java.io.*;
import java.net.*;

public class ChatHandler implements Runnable {
    private Socket socket;
    private BufferedReader in;
    private PrintWriter out;
    private String nickName;
    private String currentRoom;

    public ChatHandler(Socket socket) { this.socket = socket; }
    public String getNickName() { return nickName; }
    public String getInetAddressName() { return nickName != null ? nickName : socket.getInetAddress().toString(); }

    @Override
    public void run() {
        try {
            in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            out = new PrintWriter(socket.getOutputStream(), true);

            while (true) {
                // 🚀 모든 프롬프트 요구 안내도 JSON 포맷으로 일관되게 전송
                out.println(MultiRoomServer.createJsonPacket("INPUT_REQ", "SERVER", "사용할 닉네임을 입력하세요:"));
                nickName = in.readLine();
                if (nickName == null || nickName.trim().isEmpty()) continue;

                if (MultiRoomServer.registerUser(nickName, this)) break;
                out.println(MultiRoomServer.createJsonPacket("ERROR", "SERVER", "이미 존재하는 닉네임입니다. 다른 닉네임을 사용하세요."));
            }

            out.println(MultiRoomServer.createJsonPacket("INPUT_REQ", "SERVER", "입장할 방 이름을 입력하세요:"));
            currentRoom = in.readLine();

            MultiRoomServer.joinRoom(currentRoom, this);
            sendHelpMessage();

            String message;
            while ((message = in.readLine()) != null) {
                if (message.equalsIgnoreCase("/exit")) break;
                if (message.equalsIgnoreCase("/help") || message.equalsIgnoreCase("/도움말")) {
                    sendHelpMessage();
                    continue;
                }

                if (message.startsWith("/w ")) {
                    String[] tokens = message.split(" ", 3);
                    if (tokens.length >= 3) {
                        String targetNick = tokens[1];
                        String whisperMsg = tokens[2];
                        if (MultiRoomServer.sendWhisper(targetNick, whisperMsg, this.nickName)) {
                            sendMessage(MultiRoomServer.createJsonPacket("WHISPER_MY", targetNick, whisperMsg));
                        } else {
                            sendMessage(MultiRoomServer.createJsonPacket("ERROR", "SERVER", "존재하지 않거나 오프라인인 유저입니다."));
                        }
                    } else {
                        sendMessage(MultiRoomServer.createJsonPacket("ERROR", "SERVER", "사용법이 잘못되었습니다. (/w 닉네임 메시지)"));
                    }
                    continue;
                }

                // 🚀 [해결] 생짜 컬러문자열 대신 순수 데이터를 JSON 패킷으로 가공하여 전송
                MultiRoomServer.broadcastToRoomExceptMe(currentRoom, MultiRoomServer.createJsonPacket("CHAT", nickName, message), this);
                sendMessage(MultiRoomServer.createJsonPacket("CHAT_MY", "나", message));
            }
        } catch (IOException e) {
            MultiRoomServer.log(getInetAddressName() + " 비정상 종료");
        } finally {
            if (currentRoom != null) MultiRoomServer.leaveRoom(currentRoom, this);
            MultiRoomServer.removeUser(nickName);
            try { socket.close(); } catch (IOException e) { }
        }
    }

    private void sendHelpMessage() {
        // 🚀 [해결] 개행과 정렬 문구를 단일 패킷 스트링으로 통합하여 HELP 타입으로 전송
        String helpContent = "--------------------------------------------------\\n"
                + "✨ " + nickName + "님, [" + currentRoom + "] 방에 오신 것을 환영합니다! ✨\\n"
                + "[도움말] 아래 명령어를 언제든지 사용할 수 있습니다.\\n"
                + "💡 /help 또는 /도움말 : 안내창을 다시 봅니다.\\n"
                + "💡 /w [닉네임] [메시지] : 특정 유저에게 귓속말을 보냅니다.\\n"
                + "💡 /exit : 채팅방을 안전하게 퇴장합니다.\\n"
                + "--------------------------------------------------";
        sendMessage(MultiRoomServer.createJsonPacket("HELP", "SERVER", helpContent));
    }

    public void sendMessage(String message) { if (out != null) out.println(message); }
}