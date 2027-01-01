package com.kiosk.store.admin;

import com.kiosk.store.config.StoreProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

/** Saves product photos to disk under a random name. Only real JPEG and PNG files get through. */
@Component
class ImageStorage {
    private static final int MAX_SIDE = 6000;

    private final Path directory;

    ImageStorage(StoreProperties store) {
        this.directory = store.uploadDir().toAbsolutePath().normalize();
    }

    /** @return the address the image is served from */
    String save(MultipartFile upload) throws IOException {
        byte[] bytes = upload.getBytes();
        String fileName = UUID.randomUUID() + "." + extensionOf(bytes);
        Files.createDirectories(directory);
        Files.write(directory.resolve(fileName), bytes);
        return "/uploads/" + fileName;
    }

    /** Goes by the content, never by the name or type the browser sent. */
    private static String extensionOf(byte[] bytes) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new InvalidImageException("Choose a JPEG or PNG image.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                String extension = switch (reader.getFormatName().toLowerCase(Locale.ROOT)) {
                    case "jpeg", "jpg" -> "jpg";
                    case "png" -> "png";
                    default -> throw new InvalidImageException("Choose a JPEG or PNG image.");
                };
                if (reader.getWidth(0) > MAX_SIDE || reader.getHeight(0) > MAX_SIDE) {
                    throw new InvalidImageException("Choose an image no larger than " + MAX_SIDE + " pixels on a side.");
                }
                return extension;
            } catch (IOException | IndexOutOfBoundsException e) {
                throw new InvalidImageException("That image could not be read. Try another file.");
            } finally {
                reader.dispose();
            }
        }
    }

    static class InvalidImageException extends RuntimeException {
        InvalidImageException(String message) {
            super(message);
        }
    }
}
