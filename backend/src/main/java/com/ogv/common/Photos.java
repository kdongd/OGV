package com.ogv.common;

import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.UUID;

import static com.ogv.common.Checks.require;

@Component
@RequiredArgsConstructor
public class Photos {
    private final Store db;

    public byte[] normalized(MultipartFile photo) {
        require(!photo.isEmpty() && photo.getSize()<=8*1024*1024,"사진은 최대 8MB입니다.");
        try (var bytes=photo.getInputStream(); var stream=ImageIO.createImageInputStream(bytes)) {
            var readers=ImageIO.getImageReaders(stream);
            require(readers.hasNext(),"사진을 읽을 수 없습니다.");
            var reader=readers.next();
            try {
                reader.setInput(stream);
                require(reader.getFormatName().matches("(?i)JPEG|PNG"),"JPEG 또는 PNG를 사용해 주세요.");
                int w=reader.getWidth(0),h=reader.getHeight(0);
                require((long)w*h<=20000000,"이미지 크기를 줄여 주세요.");
                var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
                var graphics=image.createGraphics();
                try { graphics.drawImage(reader.read(0),0,0,null); }
                finally { graphics.dispose(); }
                var output=new ByteArrayOutputStream();
                ImageIO.write(image,"jpeg",output);
                return output.toByteArray();
            } finally { reader.dispose(); }
        } catch (IOException | IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_PHOTO","사진을 확인해 주세요.");
        }
    }

    public String save(byte[] content) {
        String key=UUID.randomUUID().toString();
        db.update("INSERT INTO photos(photo_key,content) VALUES(?,?)",key,content);
        return key;
    }

    public ResponseEntity<byte[]> image(Object key) {
        if (key==null) throw ApiException.notFound();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG)
                .body((byte[])db.one("SELECT content FROM photos WHERE photo_key=?",key).get("content"));
    }
}
