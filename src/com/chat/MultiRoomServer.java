package com.chat;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class MultiRoomServer {
    private static final int PORT = 50001;
    private static final int MAX_USERS = 3;

    private static Map<String, List<ChatHandler>> rooms = new ConcurrentHashMap<>();
    private static Map<String, ChatHandler> allUsers = new ConcurrentHashMap<>();
    private static ExecutorService threadPool = Executors.newFixedThreadPool(MAX_USERS);
    private static final String LOG_FILE = "server_access_log.txt";

    public static void main(String[] args) {
        log("--- 멀티룸 채팅 서버 시작 (Port: " + PORT + ") ---");
        System.out.println("[안내] 서버 콘솔 명령어를 사용할 수 있습니다. (/list, /user [방이름])");

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log("서버 종료 중... 안전하게 자원을 해제합니다.");
            threadPool.shutdown();
        }));

        startServerConsoleThread();

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            while (!threadPool.isShutdown()) {
                Socket socket = serverSocket.accept();

                if (allUsers.size() >= MAX_USERS) {
                    log("접속 거부 (서버 허용 인원 초과): " + socket.getInetAddress());
                    PrintWriter rejectOut = new PrintWriter(socket.getOutputStream(), true);
                    rejectOut.println(createJsonPacket("REJECT", "SERVER", "서버 동시 접속 인원(" + MAX_USERS + "명)을 초과했습니다."));
                    socket.close();
                    continue;
                }

                log("새로운 클라이언트 연결 수락: " + socket.getInetAddress());
                ChatHandler handler = new ChatHandler(socket);
                threadPool.execute(handler);
            }
        } catch (IOException e) {
            if (!threadPool.isShutdown()) e.printStackTrace();
        }
    }

    public static String createJsonPacket(String type, String sender, String message) {
        return String.format("{\"type\":\"%s\", \"sender\":\"%s\", \"message\":\"%s\"}", type, sender, message);
    }

    public static synchronized void log(String msg) {
        String logEntry = "[" + new java.util.Date() + "] " + msg;
        System.out.println(logEntry);
        try (FileWriter fw = new FileWriter(LOG_FILE, true);
             PrintWriter pw = new PrintWriter(fw)) {
            pw.println(logEntry);
        } catch (IOException e) {
            System.err.println("로그 파일 저장 실패: " + e.getMessage());
        }
    }

    private static void startServerConsoleThread() {
        Thread consoleThread = new Thread(() -> {
            try (BufferedReader serverIn = new BufferedReader(new InputStreamReader(System.in))) {
                String input;
                while ((input = serverIn.readLine()) != null) {
                    input = input.trim();
                    if (input.equalsIgnoreCase("/list")) {
                        System.out.println(getRoomList());
                    } else if (input.startsWith("/user ")) {
                        String targetRoom = input.substring(6).trim();
                        System.out.println(getUserListInRoom(targetRoom));
                    } else {
                        System.out.println("\u001B[31m[서버 알림] 알 수 없는 명령어입니다. (/list 또는 /user [방이름] 사용)\u001B[0m");
                    }
                }
            } catch (IOException e) { log("서버 콘솔 입력 오류"); }
        });
        consoleThread.setDaemon(true);
        consoleThread.start();
    }

    public static synchronized boolean registerUser(String nickName, ChatHandler handler) {
        if (allUsers.containsKey(nickName)) return false;
        allUsers.put(nickName, handler);
        log("유저 등록 성공: " + nickName);
        return true;
    }

    public static synchronized void removeUser(String nickName) {
        if (nickName != null) {
            allUsers.remove(nickName);
            log("유저 등록 해제: " + nickName);
        }
    }

    public static synchronized boolean sendWhisper(String targetNick, String message, String senderNick) {
        ChatHandler target = allUsers.get(targetNick);
        if (target != null) {
            target.sendMessage(createJsonPacket("WHISPER", senderNick, message));
            log("[귓속말] " + senderNick + " -> " + targetNick + " : " + message);
            return true;
        }
        return false;
    }

    public static synchronized String getRoomList() {
        if (rooms.isEmpty()) return "\u001B[31m[서버 관리창] 현재 개설된 채팅방이 없습니다.\u001B[0m";
        StringBuilder sb = new StringBuilder("\u001B[36m--- [서버 관리창: 채팅방 목록] ---\n");
        for (String roomName : rooms.keySet()) {
            sb.append("🏠 ").append(roomName).append(" (").append(rooms.get(roomName).size()).append("명 접속 중)\n");
        }
        sb.append("---------------------------------------\u001B[0m");
        return sb.toString();
    }

    public static synchronized String getUserListInRoom(String roomName) {
        List<ChatHandler> clients = rooms.get(roomName);
        if (clients == null || clients.isEmpty()) return "\u001B[31m[서버 관리창] 존재하지 않거나 비어있는 방입니다.\u001B[0m";
        StringBuilder sb = new StringBuilder("\u001B[32m--- [서버 관리창: " + roomName + " 방 유저 목록] ---\n");
        for (ChatHandler client : clients) {
            sb.append("👤 ").append(client.getNickName()).append("\n");
        }
        sb.append("---------------------------------------------------\u001B[0m");
        return sb.toString();
    }

    public static synchronized void broadcastToRoom(String roomName, String message) {
        List<ChatHandler> roomClients = rooms.get(roomName);
        if (roomClients != null) {
            for (ChatHandler client : new ArrayList<>(roomClients)) {
                client.sendMessage(message);
            }
        }
    }

    public static synchronized void broadcastToRoomExceptMe(String roomName, String message, ChatHandler me) {
        List<ChatHandler> roomClients = rooms.get(roomName);
        if (roomClients != null) {
            for (ChatHandler client : new ArrayList<>(roomClients)) {
                if (client != me) {
                    client.sendMessage(message);
                }
            }
        }
    }

    public static synchronized void joinRoom(String roomName, ChatHandler client) {
        rooms.computeIfAbsent(roomName, k -> new CopyOnWriteArrayList<>()).add(client);
        log(client.getNickName() + "님이 [" + roomName + "] 방에 입장");
        broadcastToRoom(roomName, createJsonPacket("SYSTEM", "SERVER", client.getInetAddressName() + "님이 입장하셨습니다."));
    }

    public static synchronized void leaveRoom(String roomName, ChatHandler client) {
        List<ChatHandler> roomClients = rooms.get(roomName);
        if (roomClients != null) {
            roomClients.remove(client);
            log(client.getNickName() + "님이 [" + roomName + "] 방에서 퇴장");
            if (roomClients.isEmpty()) rooms.remove(roomName);
            else broadcastToRoom(roomName, createJsonPacket("SYSTEM", "SERVER", client.getInetAddressName() + "님이 퇴장하셨습니다."));
        }
    }
}