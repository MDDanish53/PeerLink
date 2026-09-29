package p2p.service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;

public class FileSharer {

    private final Map<Integer, ServerSocket> serverSockets = new HashMap<>();

    public int offerFile(String filePath) throws IOException {
        ServerSocket serverSocket = new ServerSocket(0); // OS assigns a free port
        serverSocket.setSoTimeout(300000); // 5 minute timeout
        int port = serverSocket.getLocalPort();
        serverSockets.put(port, serverSocket);
        System.out.println("Serving file: " + new File(filePath).getName() + " On port: " + port);
        new Thread(() -> serveFile(serverSocket, filePath, port)).start();
        return port;
    }

    private void serveFile(ServerSocket serverSocket, String filePath, int port) {
        try(serverSocket) {
            Socket clientSocket = serverSocket.accept();
            System.out.println("Client connection: " + clientSocket.getInetAddress());
            new Thread(new FileSenderHandler(clientSocket, filePath)).start();
        } catch(IOException e) {
            System.err.println("Error handling file server on port: " + port + " - " + e.getMessage());
        } finally {
            serverSockets.remove(port);
        }
    }

    private static class FileSenderHandler implements Runnable {

        private final Socket clientSocket;
        private final String filePath;

        public FileSenderHandler(Socket clientSocket, String filePath) {
            this.clientSocket = clientSocket;
            this.filePath = filePath;
        }

        @Override
        public void run() {
            try(FileInputStream fis = new FileInputStream(filePath); clientSocket) {
                OutputStream os = clientSocket.getOutputStream();
                String fileName = new File(filePath).getName();
                os.write(("Filename: " + fileName + "\n").getBytes());

                byte[] buffer = new byte[65536];
                int bytesRead;
                while((bytesRead = fis.read(buffer)) != -1) {
                    os.write(buffer, 0, bytesRead);
                }
                System.out.println("File " + fileName + " sent to " + clientSocket.getInetAddress());
            } catch(Exception ex) {
                System.err.println("Error sending file: " + ex.getMessage());
            }
        }
    }
}
