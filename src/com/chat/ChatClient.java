package com.chat;
import java.io.*;
import java.net.*;

public class ChatClient {
    public static void main(String[] args) {
        try {
            Socket socket = new Socket("localhost", 50001);

            new Thread(() -> {
                try (BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {
                    String rawJson;
                    while ((rawJson = in.readLine()) != null) {
                        rawJson = rawJson.trim();

                        if (rawJson.contains("\"type\"") && rawJson.contains("\"message\"")) {
                            String type = parseJsonField(rawJson, "type");
                            String sender = parseJsonField(rawJson, "sender");
                            String message = parseJsonField(rawJson, "message");

                            if (type.isEmpty() || message.isEmpty()) {
                                System.out.println(rawJson);
                                continue;
                            }

                            // 역개행 문자 복원
                            message = message.replace("\\n", System.lineSeparator());

                            // 🚀 오직 클라이언트 단에서만 깨끗하게 UI와 ANSI 컬러 코드를 주입하여 출력
                            switch (type) {
                                case "INPUT_REQ":
                                    System.out.println(message);
                                    break;
                                case "REJECT":
                                    System.out.println("\u001B[31m[접속 거부] " + message + "\u001B[0m");
                                    System.exit(0);
                                    break;
                                case "SYSTEM":
                                    System.out.println("\u001B[31m[시스템] " + message + "\u001B[0m");
                                    break;
                                case "ERROR":
                                    System.out.println("\u001B[31m[오류] " + message + "\u001B[0m");
                                    break;
                                case "HELP":
                                    System.out.println("\u001B[33m" + message + "\u001B[0m");
                                    break;
                                case "WHISPER":
                                    System.out.println("\u001B[35m[귓속말] " + sender + " -> 나 : " + message + "\u001B[0m");
                                    break;
                                case "WHISPER_MY":
                                    System.out.println("\u001B[35m[귓속말] 나 -> " + sender + " : " + message + "\u001B[0m");
                                    break;
                                case "CHAT_MY":
                                    System.out.println("\u001B[33m[내가 보낸 메시지]\u001B[0m : " + message);
                                    break;
                                case "CHAT":
                                    System.out.println("\u001B[32m[" + sender + "]\u001B[0m : " + message);
                                    break;
                                default:
                                    System.out.println(message);
                            }
                        } else {
                            System.out.println(rawJson);
                        }
                    }
                } catch (IOException e) {
                    System.out.println("서버와의 연결이 종료되었습니다.");
                }
            }).start();

            // 송신 메인 스레드
            try (BufferedReader consoleIn = new BufferedReader(new InputStreamReader(System.in));
                 PrintWriter out = new PrintWriter(socket.getOutputStream(), true)) {
                String input;
                while ((input = consoleIn.readLine()) != null) {
                    out.println(input);
                    if (input.equalsIgnoreCase("/exit")) break;
                }
            }
        } catch (IOException e) { e.printStackTrace(); }
    }

    private static String parseJsonField(String json, String field) {
        String targetKey = "\"" + field + "\"";
        int keyIdx = json.indexOf(targetKey);
        if (keyIdx == -1) return "";

        int colonIdx = json.indexOf(":", keyIdx);
        if (colonIdx == -1) return "";

        int startValueIdx = json.indexOf("\"", colonIdx);
        if (startValueIdx == -1) return "";
        startValueIdx += 1;

        int endValueIdx = json.indexOf("\"", startValueIdx);
        if (endValueIdx == -1) return "";

        return json.substring(startValueIdx, endValueIdx);
    }
}