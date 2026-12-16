package edu.korkyt.webnotes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@Tag("browser")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "LAB12_PASSWORD=local-test-phrase", "spring.datasource.url=jdbc:h2:mem:browser-test;DB_CLOSE_DELAY=-1"
})
class NotesBrowserTest {
    @LocalServerPort
    private int port;

    @Test
    void savesDisplaysAndRestoresMarkupAsPlainText() {
        String title = "<em>Browser example</em>";
        String body = "<strong>Characters remain plain text.</strong>";
        var options = new ChromeOptions();
        options.addArguments("--headless=new", "--window-size=1280,880");
        var browser = new ChromeDriver(options);
        try {
            var wait = new WebDriverWait(browser, Duration.ofSeconds(12));
            browser.get("http://127.0.0.1:" + port + "/");
            wait.until(ExpectedConditions.elementToBeClickable(By.id("sign-in")));
            browser.findElement(By.id("username")).sendKeys("student");
            browser.findElement(By.id("password")).sendKeys("local-test-phrase");
            browser.findElement(By.id("sign-in")).click();

            wait.until(ExpectedConditions.elementToBeClickable(By.id("save-note")));
            browser.findElement(By.id("title")).sendKeys(title);
            browser.findElement(By.id("body")).sendKeys(body);
            browser.findElement(By.id("save-note")).click();
            wait.until(ExpectedConditions.textToBe(By.id("save-status"), "Note saved."));
            wait.until(ExpectedConditions.textToBe(By.cssSelector(".note-title"), title));

            browser.navigate().refresh();
            wait.until(ExpectedConditions.textToBe(By.cssSelector(".note-title"), title));
            var note = browser.findElement(By.cssSelector("#notes-list article"));
            assertEquals(body, note.findElement(By.cssSelector(".note-body")).getText());
            assertTrue(note.findElements(By.cssSelector("em, strong")).isEmpty());

            note.findElement(By.cssSelector("button.delete")).click();
            wait.until(ExpectedConditions.textToBe(By.id("list-status"), "No notes yet."));
        } finally {
            browser.quit();
        }
    }
}
