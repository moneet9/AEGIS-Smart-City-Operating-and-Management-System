package city.aegis.simulator.engine;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.function.Consumer;

public final class TruthCsv implements Consumer<SimulationEngine.Truth>, AutoCloseable {
    private final BufferedWriter writer;
    public TruthCsv(Path path) {
        try {
            Path parent=path.toAbsolutePath().getParent();
            Files.createDirectories(parent);
            boolean header=!Files.exists(path) || Files.size(path)==0;
            writer=Files.newBufferedWriter(path,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
            if(header) { writer.write("assetId,type,start,end,severity"); writer.newLine(); writer.flush(); }
        } catch(IOException e) { throw new UncheckedIOException(e); }
    }
    @Override public synchronized void accept(SimulationEngine.Truth truth) {
        try {
            writer.write(csv(truth.assetId())+","+csv(truth.type())+","+truth.start()+","+truth.end()+","+csv(truth.severity()));
            writer.newLine(); writer.flush();
        } catch(IOException e) { throw new UncheckedIOException(e); }
    }
    private static String csv(String value) { return "\"" + value.replace("\"","\"\"") + "\""; }
    @Override public void close() {
        try { writer.close(); } catch(IOException e) { throw new UncheckedIOException(e); }
    }
}
