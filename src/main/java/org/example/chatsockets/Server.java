package org.example.chatsockets;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.concurrent.*;

public class Server {
    // Definimos el puerto del servidor y el max de usuarios
    private static int PORT = 8080;
    private static int MAX_USERS = 10;

    // Pool para limitar el nº de hilos según el max de usuarios
    private static ExecutorService pool = Executors.newFixedThreadPool(MAX_USERS);
    // Lista de salidas de todos los usuarios conectados para realizar el broadcast
    private static Set<PrintWriter> writers = ConcurrentHashMap.newKeySet();
    // Lista de salas de chat
    private static ConcurrentHashMap<String, Set<PrintWriter>> rooms = new ConcurrentHashMap<>();
    // Lista de nombre de usuarios conectados
    private static ConcurrentHashMap<PrintWriter, String> listUsers = new ConcurrentHashMap<>();

    public static void main(String[] args) {
        System.out.println("Servidor corriendo en el puerto " + PORT);

        // El socket escucha las nuevas conexiones
        try(ServerSocket server = new ServerSocket(PORT)) {
            // Acepta usuarios constantemente
            while (true) {
                // Espera la conexión de usuario
                Socket socket = server.accept();
                // Atendemos al usuario con un hilo del pool
                pool.execute(new UserManager(socket));
            }
        } catch (Exception e) {
            System.err.println("Error en el servidor: " + e.getMessage());
        } finally {
            // Cierra el pool de manera ordenada
            pool.shutdown();
        }
    }

    // Enviar el mensaje a todos los usuarios conectados
    private static void broadcast(String message) {
        for (PrintWriter writer : writers) {
            writer.println(message);
        }
    }

    // Enviar mensajes a todos los usarios del chat al que este conectado
    private static void sendMessageRoom(String room, String message) {
        var roomChat = rooms.get(room);
        for (PrintWriter writer : roomChat) {
            writer.println(message);
        }
    }

    // Atiende al usuario
    private static class UserManager implements Runnable {
        private Socket socket;
        private String actualRoom; // Sala actual del usuario

        UserManager(Socket socket) {
            this.socket = socket;
        }

        @Override
        public void run() {
            // Enviar mensajes a este usuario
            PrintWriter writer = null;
            // Nombre por defecto
            String name = "Usuario";
            // Indicar que se cerró al escribir "salir"
            boolean quitText = false;

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))){
                // Enviar mensajes a este usuario
                writer = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
                // Obtener nombre usuario y agregarlo a la lista de usuarios
                name = reader.readLine();
                writers.add(writer);
                listUsers.put(writer, name);
                // Mensaje global de que se conecto
                broadcast("Info: " + name + " se ha conectado.");

                // Leer los mensajes
                String text;
                while ((text = reader.readLine()) != null) {
                    // Si se escribe salir abandona el chat
                    if (text.equalsIgnoreCase("salir")) {
                        quitText = true;
                        break;
                    }

                    // Comando para expulsar a un usario de un chat
                    if (text.startsWith("/remove ")) {
                        String userName = text.substring(8);

                        // Si no esta en ningun chat lo ignoramos
                        if (actualRoom != null) {
                            // Recorrer los uusarios conectados en la sala
                            for (PrintWriter removeWriter : rooms.get(actualRoom)) {
                                // Obtnener el nombre del usuario para comparar
                                String user = listUsers.get(removeWriter);
                                // Si el usuario coincide con el usario a eliminar, lo eliminamos
                                if (user.equals(userName)) {
                                    sendMessageRoom(actualRoom, "Info: El usuario: " + userName + " ha sido expulsado.");
                                    rooms.get(actualRoom).remove(removeWriter);
                                }
                            }
                        }

                        continue;
                    }

                    // Comando para crear una sala nueva
                    if (text.startsWith("/create ")) {
                        String newRoom = text.substring(8);

                        // Si el chat no existe lo podemos crear
                        if (!rooms.containsKey(newRoom)) {
                            rooms.put(newRoom, ConcurrentHashMap.newKeySet());
                            broadcast("Info: Se a creado la sala: " + newRoom + ".");
                        } else {
                            writer.println("Info: La sala: " + newRoom + " ya existe.");
                        }

                        continue;
                    }

                    // Comando para poder unirte a un chat ya creado
                    if (text.startsWith("/join ")) {
                        String newRoom = text.substring(6);

                        // Verificar que la sala existe
                        if (!rooms.containsKey(newRoom)) {
                            broadcast("Info: Esta sala: " + newRoom + " no existe.");
                            continue;
                        }

                        // Si viene de otro chat salimos de este
                        if (actualRoom != null) {
                            sendMessageRoom( actualRoom, "Info: El usuario: " + name + " salio de la sala.");
                            rooms.get(actualRoom).remove(writer);
                        }

                        actualRoom = newRoom;
                        // Agregar el usuario al chat nuevo
                        rooms.get(newRoom).add(writer);
                        sendMessageRoom( actualRoom, "Info: El usuario: " + name + " se ha unido.");
                        continue;
                    }

                    // Enviar mensaje dependiendo si esta en chat o no
                    if (actualRoom != null) {
                        sendMessageRoom(actualRoom, name + ": " + text + " [" + date() + "]");
                    } else {
                        writer.println("Info: Debes unirte o crear una sala.");
                    }
                    // Reenviar a todos el mensaje
                    // broadcast(name + ": " + text);
                }
            } catch (Exception e) {
                System.err.println("Error: " + e.getMessage());
            } finally {
                quitUser(socket, writer, name, quitText, actualRoom);
            }
        }
    }

    // Desconectar al usuario
    private static void quitUser(Socket socket, PrintWriter writer, String name, boolean quitText, String actualRoom) {
        // Quitar al usuario de la lista
        if (writer != null) {
            writers.remove(writer);
            listUsers.remove(writer);
        }
        // Aviso global de la desconexion
        if (quitText) broadcast(name + ": Adios");
        if (actualRoom != null) {
            sendMessageRoom(actualRoom, "Info: " + name + " se ha desconectado.");
            rooms.get(actualRoom).remove(writer);
        } else {
            broadcast("Info: " + name + " se ha desconectado.");
        }
        // Cerrar el socket
        try {
            socket.close();
        } catch (Exception e) {}
    }

    // Funcion para agregar la fecha al mensje
    private static String date() {
        return LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
    }
}