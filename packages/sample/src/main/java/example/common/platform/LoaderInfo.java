package example.common.platform;

public interface LoaderInfo {
    static boolean installed(String id) {
        return LoaderInfoBinding.create().isLoaded(id);
    }

    boolean isLoaded(String id);
}
