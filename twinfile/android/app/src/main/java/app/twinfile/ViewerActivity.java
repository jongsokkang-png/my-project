package app.twinfile;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.MediaController;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;

public class ViewerActivity extends Activity {
    @Override
    protected void onCreate(Bundle bundle) {
        String str;
        super.onCreate(bundle);
        File file = new File(getIntent().getStringExtra("path"));
        String stringExtra = getIntent().getStringExtra("kind");
        setTitle(file.getName());
        FrameLayout frameLayout = new FrameLayout(this);
        frameLayout.setFitsSystemWindows(true);
        try {
            if ("image".equals(stringExtra)) {
                frameLayout.setBackgroundColor(-16777216);
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(file.getPath(), options);
                options.inSampleSize = 1;
                while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 4096) {
                    options.inSampleSize *= 2;
                }
                options.inJustDecodeBounds = false;
                Bitmap decodeFile = BitmapFactory.decodeFile(file.getPath(), options);
                if (decodeFile == null) {
                    throw new IOException("이미지를 열 수 없습니다");
                }
                ImageView imageView = new ImageView(this);
                imageView.setImageBitmap(decodeFile);
                frameLayout.addView(imageView, new FrameLayout.LayoutParams(-1, -1));
            } else if ("media".equals(stringExtra)) {
                frameLayout.setBackgroundColor(-16777216);
                VideoView videoView = new VideoView(this);
                frameLayout.addView(videoView, new FrameLayout.LayoutParams(-1, -1, 17));
                MediaController mediaController = new MediaController(this);
                mediaController.setAnchorView(videoView);
                videoView.setMediaController(mediaController);
                videoView.setVideoPath(file.getPath());
                videoView.start();
            } else {
                frameLayout.setBackgroundColor(-1);
                int min = (int) Math.min(file.length(), 1048576L);
                byte[] bArr = new byte[min];
                DataInputStream dataInputStream = new DataInputStream(new FileInputStream(file));
                try {
                    dataInputStream.readFully(bArr);
                    try {
                        str = Charset.forName("UTF-8").newDecoder().decode(ByteBuffer.wrap(bArr)).toString();
                    } catch (CharacterCodingException e) {
                        str = new String(bArr, "EUC-KR");
                    }
                    if (file.length() > min) {
                        str = str + "\n\n--- 파일이 커서 앞 1MB만 표시합니다 ---";
                    }
                    ScrollView scrollView = new ScrollView(this);
                    TextView textView = new TextView(this);
                    textView.setText(str);
                    textView.setTextColor(-16777216);
                    textView.setTextIsSelectable(true);
                    textView.setPadding(32, 32, 32, 32);
                    scrollView.addView(textView);
                    frameLayout.addView(scrollView);
                } finally {
                    dataInputStream.close();
                }
            }
            setContentView(frameLayout);
        } catch (Throwable th) {
            Toast.makeText(this, "열기 실패: " + th.getMessage(), 1).show();
            finish();
        }
    }
}
